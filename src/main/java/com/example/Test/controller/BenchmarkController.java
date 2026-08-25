package com.example.Test.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.Test.benchmark.BenchmarkService;

import java.util.Map;

@RestController
@RequestMapping("/benchmark")
public class BenchmarkController {
    private final BenchmarkService benchmarkService;

    public BenchmarkController(BenchmarkService benchmarkService) {
        this.benchmarkService = benchmarkService;
    }

    @GetMapping("/run")
    public Map<String, Object> run(
            @RequestParam(defaultValue = "100") int iterations,
            @RequestParam(defaultValue = "10") int concurrency
    ) throws Exception {
        return benchmarkService.run(iterations, concurrency);
    }
}
