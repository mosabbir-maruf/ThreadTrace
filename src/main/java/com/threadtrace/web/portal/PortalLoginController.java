package com.threadtrace.web.portal;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PortalLoginController {

    @GetMapping("/login")
    String login() {
        return "portal/login";
    }
}
