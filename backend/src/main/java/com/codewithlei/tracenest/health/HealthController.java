package com.codewithlei.tracenest.health;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/backend")
public class HealthController {

    @GetMapping("/api/v1/health")
    public Status health(){
        return new Status("up");
    }
}
