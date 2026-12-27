package com.workmap;

import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.mapper.AccountDao;
import com.workmap.model.User;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Arrays;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class WorkMapApplication {

    public static void main(String[] args) {
        boolean resetAdmin = Arrays.asList(args).contains("--reset-admin");
        SpringApplication app = new SpringApplication(WorkMapApplication.class);
        if (resetAdmin) {
            // 本地 CLI 救场模式：不绑定 HTTP 端口，在 Web 服务未运行时直接重置管理员密码
            app.setWebApplicationType(WebApplicationType.NONE);
            try (ConfigurableApplicationContext context = app.run(args)) {
                resetAdminPassword(context);
            }
        } else {
            app.run(args);
        }
    }

    private static void resetAdminPassword(ConfigurableApplicationContext context) {
        AccountDao accountDao = context.getBean(AccountDao.class);
        PasswordEncoder encoder = context.getBean(PasswordEncoder.class);
        User admin = accountDao.findFirstAdmin()
                .orElseThrow(() -> new IllegalStateException("系统中不存在 SYSTEM_ADMIN 账号"));
        String password = Ids.tempPassword();
        String now = Hashes.now();
        accountDao.updatePassword(admin.id(), encoder.encode(password), false, now);
        accountDao.updateStatus(admin.id(), "ACTIVE", false, now);
        accountDao.deleteSessionsForUser(admin.id());
        System.out.println("=========================================================");
        System.out.println(" WorkMap 管理员密码已重置（仅本次明文展示）");
        System.out.println(" 账号: " + admin.username());
        System.out.println(" 新密码: " + password);
        System.out.println(" 该管理员所有会话已强制下线，请立即登录并妥善保存");
        System.out.println("=========================================================");
    }
}