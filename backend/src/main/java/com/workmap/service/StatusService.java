package com.workmap.service;

import com.workmap.common.ApiException;
import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.common.Validation;
import com.workmap.dto.Requests;
import com.workmap.mapper.StatusDao;
import com.workmap.mapper.TaskAssigneeDao;
import com.workmap.model.TaskStatus;
import com.workmap.security.SessionUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class StatusService {

    private final StatusDao statusDao;
    private final TaskAssigneeDao assigneeDao;
    private final TeamService teamService;
    private final AuditService auditService;
    private final TaskAggregationService aggregationService;

    public StatusService(StatusDao statusDao, TaskAssigneeDao assigneeDao, TeamService teamService,
                         AuditService auditService, TaskAggregationService aggregationService) {
        this.statusDao = statusDao;
        this.assigneeDao = assigneeDao;
        this.teamService = teamService;
        this.auditService = auditService;
        this.aggregationService = aggregationService;
    }

    public List<Map<String, Object>> list(SessionUser actor, String teamId) {
        teamService.requireMember(teamId, actor.id());
        return statusDao.listByTeam(teamId).stream().map(Views::status).toList();
    }

    @Transactional
    public Map<String, Object> create(SessionUser actor, String teamId, Requests.CreateStatus req) {
        teamService.requireManagerOfActiveTeam(teamId, actor.id());
        String name = Validation.required(req.name(), "状态名称", 20);
        String color = Validation.color(req.color());
        String category = Validation.category(req.category());
        if (statusDao.countActiveByName(teamId, name, null) > 0) {
            throw ApiException.conflict("STATUS_NAME_TAKEN", "同团队已存在同名的有效状态");
        }
        int sort = req.sortOrder() == null ? nextSort(teamId) : req.sortOrder();
        TaskStatus status = new TaskStatus(Ids.newId("st"), teamId, name, color, category, sort,
                false, false, 0, Hashes.now());
        statusDao.insert(status);
        auditService.log("STATUS_CREATE", "TEAM", teamId, teamService.requireTeam(teamId).name(),
                Map.of("statusName", name, "category", category));
        return Views.status(status);
    }

    @Transactional
    public Map<String, Object> update(SessionUser actor, String teamId, String statusId,
                                      Requests.PatchStatus req) {
        teamService.requireManagerOfActiveTeam(teamId, actor.id());
        TaskStatus current = statusDao.findActiveById(statusId)
                .filter(s -> s.teamId().equals(teamId))
                .orElseThrow(() -> ApiException.notFound("状态不存在"));
        String name = req.name() == null ? current.name() : Validation.required(req.name(), "状态名称", 20);
        String color = req.color() == null ? current.colorHex() : Validation.color(req.color());
        String category = req.category() == null ? current.category() : Validation.category(req.category());
        int sort = req.sortOrder() == null ? current.sortOrder() : req.sortOrder();
        if (current.defaultInitial() && !isWorking(category)) {
            throw ApiException.conflict("INITIAL_STATUS_INVALID", "默认初始状态必须保持为 TODO 或 IN_PROGRESS 语义");
        }
        if (!name.equals(current.name()) && statusDao.countActiveByName(teamId, name, statusId) > 0) {
            throw ApiException.conflict("STATUS_NAME_TAKEN", "同团队已存在同名的有效状态");
        }
        int expectedLock = req.lockVersion() == null ? current.lockVersion() : req.lockVersion();
        TaskStatus updated = new TaskStatus(statusId, teamId, name, color, category, sort,
                current.defaultInitial(), false, expectedLock + 1, current.createdAt());
        if (statusDao.update(updated, expectedLock) == 0) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "状态已被其他成员更新，请刷新后重试");
        }
        if (!category.equals(current.category())) {
            aggregationService.recalcTasksUsingStatus(teamId, statusId);
        }
        auditService.log("STATUS_UPDATE", "TEAM", teamId, teamService.requireTeam(teamId).name(),
                Map.of("statusName", name, "category", category));
        return Views.status(statusDao.findActiveById(statusId).orElse(updated));
    }

    public Map<String, Object> usage(SessionUser actor, String teamId, String statusId) {
        teamService.requireManagerOfActiveTeam(teamId, actor.id());
        TaskStatus status = statusDao.findById(statusId)
                .filter(s -> s.teamId().equals(teamId))
                .orElseThrow(() -> ApiException.notFound("状态不存在"));
        long count = statusDao.countActiveUsage(teamId, statusId);
        return Map.of("statusId", statusId, "statusName", status.name(), "activeTaskCount", count);
    }

    @Transactional
    public Map<String, Object> delete(SessionUser actor, String teamId, String statusId, String fallbackStatusId) {
        teamService.requireManagerOfActiveTeam(teamId, actor.id());
        TaskStatus target = statusDao.findActiveById(statusId)
                .filter(s -> s.teamId().equals(teamId))
                .orElseThrow(() -> ApiException.notFound("状态不存在"));

        long working = statusDao.countActiveByCategory(teamId, "TODO")
                + statusDao.countActiveByCategory(teamId, "IN_PROGRESS");
        long terminal = statusDao.countActiveByCategory(teamId, "DONE");
        if (isWorking(target.category()) && working <= 1) {
            throw ApiException.conflict("LAST_WORKING_STATUS", "团队至少需要保留 1 个有效的工作中状态");
        }
        if ("DONE".equals(target.category()) && terminal <= 1) {
            throw ApiException.conflict("LAST_TERMINAL_STATUS", "团队至少需要保留 1 个已完成状态");
        }

        long usage = statusDao.countActiveUsage(teamId, statusId);
        TaskStatus fallback = null;
        if (usage > 0) {
            if (fallbackStatusId == null || fallbackStatusId.isBlank()) {
                throw ApiException.conflict("STATUS_IN_USE", "该状态仍被活跃任务引用，请指定替代状态",
                        Map.of("activeTaskCount", usage));
            }
            fallback = statusDao.findActiveById(fallbackStatusId)
                    .filter(s -> s.teamId().equals(teamId))
                    .filter(s -> !s.id().equals(statusId))
                    .orElseThrow(() -> ApiException.badRequest("替代状态不合法"));
            List<String> affectedTasks = assigneeDao.listActiveTaskIdsUsingStatus(teamId, statusId);
            assigneeDao.migrateStatus(teamId, statusId, fallback.id(), Hashes.now());
            aggregationService.recalcAll(affectedTasks);
            statusDao.softDelete(statusId);
            transferInitialIfNeeded(teamId, target);
            int migrated = affectedTasks.size();
            auditService.log("STATUS_DELETE", "TEAM", teamId, teamService.requireTeam(teamId).name(),
                    Map.of("statusName", target.name(), "fallback", fallback.name(), "migrated", migrated));
            return Map.of("deleted", true, "migrated", migrated, "fallbackStatusId", fallback.id());
        }
        statusDao.softDelete(statusId);
        transferInitialIfNeeded(teamId, target);
        auditService.log("STATUS_DELETE", "TEAM", teamId, teamService.requireTeam(teamId).name(),
                Map.of("statusName", target.name(), "migrated", 0));
        return Map.of("deleted", true, "migrated", 0);
    }

    private void transferInitialIfNeeded(String teamId, TaskStatus deleted) {
        if (!deleted.defaultInitial()) {
            return;
        }
        TaskStatus newInitial = statusDao.listActive(teamId).stream()
                .filter(s -> isWorking(s.category()))
                .findFirst()
                .orElseThrow(() -> ApiException.conflict("NO_INITIAL_STATUS", "团队缺少可用的工作中状态"));
        statusDao.setInitial(teamId, newInitial.id());
    }

    private static boolean isWorking(String category) {
        return "TODO".equals(category) || "IN_PROGRESS".equals(category);
    }

    private int nextSort(String teamId) {
        return statusDao.listByTeam(teamId).stream()
                .mapToInt(TaskStatus::sortOrder).max().orElse(0) + 1;
    }
}