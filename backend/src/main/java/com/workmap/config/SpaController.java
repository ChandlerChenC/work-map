package com.workmap.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * SPA 历史路由回退：非 API 业务路径统一返回 index.html，由前端路由接管。
 */
@Controller
public class SpaController {

    @GetMapping({
            "/",
            "/login",
            "/setup",
            "/change-password",
            "/invite/**",
            "/reset-password/**",
            "/admin",
            "/admin/**",
            "/workspace"
    })
    public String index() {
        return "forward:/index.html";
    }
}