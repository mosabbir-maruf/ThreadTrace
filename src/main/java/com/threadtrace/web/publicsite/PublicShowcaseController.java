package com.threadtrace.web.publicsite;

import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PublicShowcaseController {
    private static final DateTimeFormatter UTC_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    @GetMapping("/")
    String home(Model model) {
        addCommonTelemetry(model, "hub");
        return "public/home";
    }

    @GetMapping("/evidence")
    String evidence(Model model) {
        addCommonTelemetry(model, "evidence");
        Runtime runtime = Runtime.getRuntime();
        long heapUsedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        long heapMaxMb = runtime.maxMemory() / (1024 * 1024);
        model.addAttribute("javaVersion", System.getProperty("java.version"));
        model.addAttribute("cpuCount", runtime.availableProcessors());
        model.addAttribute("heapUsedMb", heapUsedMb);
        model.addAttribute("heapMaxMb", heapMaxMb);
        model.addAttribute("uptimeSec", ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        return "public/evidence";
    }

    @GetMapping("/docs")
    String docs(Model model) {
        addCommonTelemetry(model, "docs");
        return "public/docs";
    }

    private void addCommonTelemetry(Model model, String section) {
        model.addAttribute("publicNav", section);
        model.addAttribute("renderedAt", UTC_FMT.format(Instant.now()));
    }
}
