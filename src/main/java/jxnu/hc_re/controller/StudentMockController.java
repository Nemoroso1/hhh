package jxnu.hc_re.controller;

import java.util.Date;
import java.util.List;
import java.util.Map;

import jxnu.hc_re.mapper.AssignmentMapper;
import jxnu.hc_re.mapper.StudentMapper;
import jxnu.hc_re.mapper.SubmissionMapper;
import jxnu.hc_re.pojo.Assignment;
import jxnu.hc_re.pojo.Result;
import jxnu.hc_re.pojo.Student;
import jxnu.hc_re.pojo.Submission;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模拟学生端（无需登录，用于测试提交作业）
 */
@RestController
@RequestMapping("/student-mock")
public class StudentMockController {

    @Autowired
    private AssignmentMapper assignmentMapper;

    @Autowired
    private StudentMapper studentMapper;

    @Autowired
    private SubmissionMapper submissionMapper;

    /** 获取所有作业 */
    @GetMapping("/assignments")
    public Result<List<Assignment>> getAllAssignments() {
        return Result.success(assignmentMapper.findAll());
    }

    /** 获取所有学生 */
    @GetMapping("/students")
    public Result<List<Student>> getAllStudents() {
        return Result.success(studentMapper.findAllStudents());
    }

    /** 提交作业（已提交过则覆盖） */
    @PostMapping("/submit")
    public Result<String> submit(@RequestBody Map<String, Object> body) {
        String assignmentName = (String) body.get("assignmentName");
        String studentId = (String) body.get("studentId");

        // 检查是否已提交过
        List<Submission> existing = submissionMapper.findByAssignmentName(assignmentName);
        boolean isUpdate = existing.stream().anyMatch(s -> s.getStudentId().equals(studentId));

        Submission submission = new Submission();
        submission.setAssignmentName(assignmentName);
        submission.setStudentId(studentId);
        submission.setSubmissionTime(new Date());
        submission.setFilepath((String) body.get("filepath"));
        submission.setOriginalFilename((String) body.get("originalFilename"));

        submissionMapper.insert(submission);
        return Result.success(isUpdate ? "已覆盖之前的提交，评分已重置" : "提交成功");
    }
}
