package jxnu.hc_re.controller;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import jxnu.hc_re.mapper.SubmissionMapper;
import jxnu.hc_re.pojo.Result;

@RestController
@RequestMapping("/ai")
public class AiController {

    @Value("${upload.path}")
    private String uploadPath;

    @Autowired
    private SubmissionMapper submissionMapper;

    private final RestTemplate restTemplate;

    private static final String AI_SERVICE = "http://localhost:8000";

    public AiController() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.restTemplate = new RestTemplate(factory);
    }

    /** AI 评阅：发送学生文件到 AI 服务获取评分和评语 */
    @SuppressWarnings("unchecked")
    @PostMapping("/grade")
    public Result<Map<String, Object>> aiGrade(@RequestBody Map<String, Object> body) {
        String filepath = (String) body.get("filepath");
        String requirement = (String) body.get("requirement");

        if (filepath == null || requirement == null || requirement.isBlank()) {
            return Result.error("缺少文件路径或作业要求");
        }

        try {
            // 解析文件路径
            String relative = filepath.replace("\\", "/");
            if (relative.startsWith("/uploads/")) {
                relative = relative.substring(9);
            } else if (relative.startsWith("/")) {
                relative = relative.substring(1);
            }
            Path base = Paths.get(uploadPath).toAbsolutePath().normalize();
            File file = base.resolve(relative).normalize().toFile();
            if (!file.exists()) {
                return Result.error("文件不存在: " + filepath);
            }

            // 构建 multipart 请求
            MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
            form.add("assignment", requirement);
            form.add("file", new FileSystemResource(file));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);

            HttpEntity<MultiValueMap<String, Object>> request =
                    new HttpEntity<>(form, headers);

            // 调用 Python AI 服务
            ResponseEntity<Map> response = restTemplate.postForEntity(
                    AI_SERVICE + "/api/v1/grade/upload", request, Map.class);

            Map<String, Object> result = response.getBody();
            if (result == null) {
                return Result.error("AI 服务返回为空");
            }

            if (result.containsKey("error")) {
                return Result.error("AI 评阅失败: " + result.get("error"));
            }

            return Result.success(result);

        } catch (Exception e) {
            return Result.error("AI 服务调用失败: " + e.getMessage());
        }
    }

    /** AIGC 文本检测 */
    @SuppressWarnings("unchecked")
    @PostMapping("/aigc-detect")
    public Result<Map<String, Object>> aigcDetect(@RequestBody Map<String, Object> body) {
        String text = (String) body.get("text");
        if (text == null || text.isBlank()) {
            return Result.error("缺少待检测文本");
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            Map<String, String> reqBody = Map.of("text", text);
            HttpEntity<Map<String, String>> request = new HttpEntity<>(reqBody, headers);

            ResponseEntity<Map> response = restTemplate.postForEntity(
                    AI_SERVICE + "/api/v1/aigc/detect", request, Map.class);

            Map<String, Object> result = response.getBody();
            if (result == null) {
                return Result.error("AIGC 服务返回为空");
            }

            if (result.containsKey("error")) {
                return Result.error("AIGC 检测失败: " + result.get("error"));
            }

            // 只返回关键字段，去掉 raw 防止数据过大导致连接中断
            return Result.success(stripAigcResult(result));

        } catch (Exception e) {
            return Result.error("AIGC 服务调用失败: " + e.getMessage());
        }
    }

    /** AIGC 文件检测：上传学生文件 → 自动提取文本 → AIGC 检测 → 结果存入数据库 */
    @SuppressWarnings("unchecked")
    @PostMapping("/aigc-detect-file")
    public Result<Map<String, Object>> aigcDetectFile(@RequestBody Map<String, Object> body) {
        String filepath = (String) body.get("filepath");
        String assignmentName = (String) body.get("assignmentName");
        String studentId = (String) body.get("studentId");

        if (filepath == null) {
            return Result.error("缺少文件路径");
        }

        try {
            String relative = filepath.replace("\\", "/");
            if (relative.startsWith("/uploads/")) {
                relative = relative.substring(9);
            } else if (relative.startsWith("/")) {
                relative = relative.substring(1);
            }
            Path base = Paths.get(uploadPath).toAbsolutePath().normalize();
            File file = base.resolve(relative).normalize().toFile();
            if (!file.exists()) {
                return Result.error("文件不存在: " + filepath);
            }

            MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
            form.add("file", new FileSystemResource(file));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);

            HttpEntity<MultiValueMap<String, Object>> request =
                    new HttpEntity<>(form, headers);

            ResponseEntity<Map> response = restTemplate.postForEntity(
                    AI_SERVICE + "/api/v1/aigc/detect/upload", request, Map.class);

            Map<String, Object> result = response.getBody();
            if (result == null) {
                return Result.error("AIGC 服务返回为空");
            }

            if (result.containsKey("error")) {
                return Result.error("AIGC 检测失败: " + result.get("error"));
            }

            // 提取结果
            Map<String, Object> stripped = stripAigcResult(result);
            int score = ((Number) stripped.get("aigc_score")).intValue();
            String label = (String) stripped.get("label");

            // 存入数据库，下次无需重新检测
            if (assignmentName != null && studentId != null) {
                submissionMapper.updateAigc(assignmentName, studentId, score);
            }

            return Result.success(stripped);

        } catch (Exception e) {
            return Result.error("AIGC 服务调用失败: " + e.getMessage());
        }
    }

    /** 从 AIGC 结果中只提取关键字段，去掉巨大的 raw 对象 */
    private Map<String, Object> stripAigcResult(Map<String, Object> result) {
        Map<String, Object> aigcResult = (Map<String, Object>) result.get("aigc_result");
        if (aigcResult != null) {
            // 文件检测返回的 aigc_result 嵌套结构
            return Map.of(
                "aigc_score", aigcResult.getOrDefault("aigc_score", 0),
                "suggestion", aigcResult.getOrDefault("suggestion", ""),
                "label", aigcResult.getOrDefault("label", "")
            );
        }
        // 文本检测返回的平铺结构
        return Map.of(
            "aigc_score", result.getOrDefault("aigc_score", 0),
            "suggestion", result.getOrDefault("suggestion", ""),
            "label", result.getOrDefault("label", "")
        );
    }
}
