package jxnu.hc_re.controller;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/file")
public class FileController {

    @Value("${upload.path}")
    private String uploadPath;

    /** 下载文件（浏览器弹出下载） */
    @GetMapping("/download")
    public ResponseEntity<InputStreamResource> download(@RequestParam String filepath) throws IOException {
        Path filePath = resolvePath(filepath);

        String filename = filePath.getFileName().toString();
        String encodedName = URLEncoder.encode(filename, StandardCharsets.UTF_8)
                .replace("+", "%20");

        String mimeType = Files.probeContentType(filePath);
        if (mimeType == null) {
            mimeType = "application/octet-stream";
        }

        InputStreamResource resource = new InputStreamResource(new FileInputStream(filePath.toFile()));

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mimeType))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + encodedName + "\"; filename*=UTF-8''" + encodedName)
                .body(resource);
    }

    /** 预览文件（浏览器内联显示） */
    @GetMapping("/preview")
    public ResponseEntity<InputStreamResource> preview(@RequestParam String filepath) throws IOException {
        Path filePath = resolvePath(filepath);

        String mimeType = Files.probeContentType(filePath);
        if (mimeType == null) {
            mimeType = "application/octet-stream";
        }

        InputStreamResource resource = new InputStreamResource(new FileInputStream(filePath.toFile()));

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mimeType))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .body(resource);
    }

    /** 上传文件 */
    @PostMapping("/upload")
    public Map<String, Object> upload(@RequestParam("file") MultipartFile file) throws IOException {
        // 生成唯一文件名，保留原始扩展名
        String originalName = file.getOriginalFilename();
        String ext = "";
        if (originalName != null && originalName.contains(".")) {
            ext = originalName.substring(originalName.lastIndexOf("."));
        }
        String savedName = UUID.randomUUID().toString() + ext;

        // 按日期创建子目录
        String dateDir = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        Path dir = Paths.get(uploadPath, dateDir).toAbsolutePath().normalize();
        Files.createDirectories(dir);

        // 保存文件
        Path target = dir.resolve(savedName);
        file.transferTo(target);

        // 返回文件路径和原始文件名
        Map<String, Object> result = new HashMap<>();
        result.put("filepath", "/uploads/" + dateDir + "/" + savedName);
        result.put("originalFilename", originalName);
        return result;
    }

    /** 解析文件路径，防止目录穿越攻击 */
    private Path resolvePath(String filepath) throws IOException {
        // 去掉开头的 /uploads/ 或 /，得到相对路径
        String relative = filepath.replace("\\", "/");
        if (relative.startsWith("/uploads/")) {
            relative = relative.substring(9);
        } else if (relative.startsWith("/")) {
            relative = relative.substring(1);
        }

        Path base = Paths.get(uploadPath).toAbsolutePath().normalize();
        Path target = base.resolve(relative).normalize();

        // 安全检查：确保目标路径在 upload 目录内
        if (!target.startsWith(base)) {
            throw new IOException("非法的文件路径");
        }

        File file = target.toFile();
        if (!file.exists()) {
            throw new IOException("文件不存在: " + filepath);
        }

        return target;
    }
}
