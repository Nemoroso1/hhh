package jxnu.hc_re.controller;

import jxnu.hc_re.config.JwtUtils;
import jxnu.hc_re.mapper.StudentMapper;
import jxnu.hc_re.mapper.TeacherMapper;
import jxnu.hc_re.pojo.LoginRequest;
import jxnu.hc_re.pojo.Result;
import jxnu.hc_re.pojo.Student;
import jxnu.hc_re.pojo.StudentLoginRequest;
import jxnu.hc_re.pojo.Teacher;
import jxnu.hc_re.service.StudentService;
import jxnu.hc_re.service.TeacherService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
public class LoginController {

    @Autowired
    private TeacherService teacherService;

    @Autowired
    private TeacherMapper teacherMapper;

    @Autowired
    private StudentService studentService;

    @Autowired
    private StudentMapper studentMapper;

    @Autowired
    private JwtUtils jwtUtils;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody LoginRequest request) {
        // 查询教师
        Teacher teacher = teacherService.findById(request.getTeacherId());
        if (teacher == null) {
            return Result.error("账号或密码错误");
        }

        String storedPassword = teacher.getPassword();

        // 兼容明文密码：如果数据库中密码不是 BCrypt 格式，先明文比对再自动升级为 BCrypt
        if (isBCrypt(storedPassword)) {
            if (!encoder.matches(request.getPassword(), storedPassword)) {
                return Result.error("账号或密码错误");
            }
        } else {
            // 明文密码比对
            if (!request.getPassword().equals(storedPassword)) {
                return Result.error("账号或密码错误");
            }
            // 自动升级：将明文密码替换为 BCrypt 哈希（直接用 mapper，避免 service 二次哈希）
            teacher.setPassword(encoder.encode(request.getPassword()));
            teacherMapper.updateTeacher(teacher);
        }

        // 签发 Token
        String token = jwtUtils.generateToken(teacher.getTeacherId(), teacher.getName(), "teacher");

        // 返回结果（不包含密码）
        Map<String, Object> data = new HashMap<>();
        data.put("token", token);

        Map<String, String> teacherInfo = new HashMap<>();
        teacherInfo.put("teacherId", teacher.getTeacherId());
        teacherInfo.put("name", teacher.getName());
        data.put("teacher", teacherInfo);

        return Result.success(data);
    }

    @PostMapping("/login/student")
    public Result<Map<String, Object>> loginStudent(@RequestBody StudentLoginRequest request) {
        // 查询学生
        Student student = studentService.findById(request.getStudentId());
        if (student == null) {
            return Result.error("账号或密码错误");
        }

        String storedPassword = student.getPassword();

        // 兼容明文密码：如果数据库中密码不是 BCrypt 格式，先明文比对再自动升级为 BCrypt
        if (isBCrypt(storedPassword)) {
            if (!encoder.matches(request.getPassword(), storedPassword)) {
                return Result.error("账号或密码错误");
            }
        } else {
            // 明文密码比对
            if (!request.getPassword().equals(storedPassword)) {
                return Result.error("账号或密码错误");
            }
            // 自动升级：将明文密码替换为 BCrypt 哈希
            student.setPassword(encoder.encode(request.getPassword()));
            studentMapper.updateStudent(student);
        }

        // 签发 Token
        String token = jwtUtils.generateToken(student.getStudentId(), student.getName(), "student");

        // 返回结果（不包含密码）
        Map<String, Object> data = new HashMap<>();
        data.put("token", token);

        Map<String, String> studentInfo = new HashMap<>();
        studentInfo.put("studentId", student.getStudentId());
        studentInfo.put("name", student.getName());
        data.put("student", studentInfo);

        return Result.success(data);
    }

    /** 判断密码是否已经是 BCrypt 格式 */
    private boolean isBCrypt(String password) {
        return password != null
                && (password.startsWith("$2a$")
                        || password.startsWith("$2b$")
                        || password.startsWith("$2y$"));
    }
}
