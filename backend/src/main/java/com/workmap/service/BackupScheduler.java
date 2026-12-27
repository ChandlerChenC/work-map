package com.workmap.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.ScheduledFuture;

/**
 * 自动备份调度器：Cron 可在 /admin/system 动态修改，修改后无需重启即可重排。
 */
@Component
public class BackupScheduler {

    private static final Logger log = LoggerFactory.getLogger(BackupScheduler.class);

    private final BackupService backupService;
    private final SettingsService settingsService;
    private final ThreadPoolTaskScheduler scheduler;
    private ScheduledFuture<?> future;

    public BackupScheduler(BackupService backupService, SettingsService settingsService) {
        this.backupService = backupService;
        this.settingsService = settingsService;
        this.scheduler = new ThreadPoolTaskScheduler();
        this.scheduler.setPoolSize(1);
        this.scheduler.setThreadNamePrefix("workmap-backup-");
        this.scheduler.setWaitForTasksToCompleteOnShutdown(true);
        this.scheduler.initialize();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        reschedule();
    }

    public synchronized void reschedule() {
        if (future != null) {
            future.cancel(false);
            future = null;
        }
        SettingsService.BackupSettings settings = settingsService.backupSettings();
        if (!settings.enabled()) {
            log.info("自动定时备份已关闭");
            return;
        }
        try {
            CronExpression expression = CronExpression.parse(settings.cron());
            CronTrigger trigger = new CronTrigger(settings.cron());
            future = scheduler.schedule(() -> {
                try {
                    backupService.runAutoBackup();
                } catch (Exception e) {
                    log.error("自动备份任务执行失败", e);
                }
            }, trigger);
            log.info("自动定时备份已启用，Cron={}，下次执行约 {}",
                    settings.cron(), expression.next(LocalDateTime.now()));
        } catch (Exception e) {
            log.warn("自动备份 Cron 配置不合法，已暂停自动备份: {}", e.getMessage());
        }
    }

    @PreDestroy
    public void shutdown() {
        if (future != null) {
            future.cancel(false);
        }
        scheduler.shutdown();
    }
}