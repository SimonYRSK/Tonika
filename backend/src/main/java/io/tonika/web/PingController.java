package io.tonika.web;

import java.time.OffsetDateTime;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class PingController {

    @GetMapping("/ping")
    public ApiResponse<PingResult> ping() {
        return ApiResponse.ok(new PingResult("up", OffsetDateTime.now().toString(), "0.0.1"));
    }

    /** 字段名必须和前端 PingResult 一致 */
    public record PingResult(String status, String time, String version) {
    }
}