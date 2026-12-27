package com.workmap.service;

import com.workmap.common.Hashes;
import com.workmap.mapper.StatusDao;
import com.workmap.mapper.TaskDao;
import com.workmap.model.TaskAssigneeView;
import com.workmap.model.TaskStatus;
import com.workmap.model.TaskView;
import com.workmap.model.Team;
import com.workmap.model.Version;
import com.workmap.security.SessionUser;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReviewService {

    private final TaskDao taskDao;
    private final StatusDao statusDao;
    private final VersionService versionService;
    private final TeamService teamService;

    public ReviewService(TaskDao taskDao, StatusDao statusDao, VersionService versionService,
                         TeamService teamService) {
        this.taskDao = taskDao;
        this.statusDao = statusDao;
        this.versionService = versionService;
        this.teamService = teamService;
    }

    public Map<String, Object> review(SessionUser actor, String versionId) {
        ReviewData d = compute(actor, versionId);
        Map<String, Object> out = new LinkedHashMap<>();

        Map<String, Object> versionInfo = new LinkedHashMap<>();
        versionInfo.put("id", d.version().id());
        versionInfo.put("name", d.version().name());
        versionInfo.put("status", d.version().status());
        versionInfo.put("isDefault", d.version().isDefault());
        out.put("version", versionInfo);

        Map<String, Object> teamInfo = new LinkedHashMap<>();
        teamInfo.put("id", d.team().id());
        teamInfo.put("name", d.team().name());
        out.put("team", teamInfo);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalTasks", d.total());
        summary.put("effectiveTasks", d.effective());
        summary.put("completedTasks", d.done());
        summary.put("cancelledTasks", d.cancelled());
        summary.put("completionRate", d.effective() == 0 ? 0 : d.done() * 100 / d.effective());
        summary.put("avgProgress", d.avgProgress());
        summary.put("blockedTasks", d.blocked());
        summary.put("carryoverWarningCount", d.warnings());
        out.put("summary", summary);

        List<Map<String, Object>> byStatus = new ArrayList<>();
        Map<String, Long> counts = countByStatus(d.tasks());
        for (TaskStatus s : d.statuses()) {
            long count = counts.getOrDefault(s.id(), 0L);
            if (count == 0 && s.deleted()) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("statusId", s.id());
            row.put("name", s.name());
            row.put("color", s.colorHex());
            row.put("category", s.category());
            row.put("count", count);
            byStatus.add(row);
        }
        out.put("byStatus", byStatus);

        List<Map<String, Object>> memberRows = new ArrayList<>();
        for (MemberStats m : d.members()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("userId", m.userId());
            row.put("name", m.name());
            row.put("taskCount", m.taskCount());
            row.put("doneCount", m.doneCount());
            row.put("avgProgress", m.avgProgress());
            row.put("netProgress", m.netProgress());
            row.put("blockedCount", m.blockedCount());
            memberRows.add(row);
        }
        out.put("members", memberRows);

        List<Map<String, Object>> blocked = new ArrayList<>();
        for (TaskView t : d.blockedTasks()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("taskId", t.id());
            row.put("title", t.title());
            row.put("assigneeName", t.assigneeName());
            row.put("assigneeNames", assigneeNames(t));
            row.put("progress", t.progress());
            row.put("statusName", t.statusName());
            row.put("carryoverCount", t.carryoverCount());
            blocked.add(row);
        }
        out.put("blockedTaskList", blocked);

        List<Map<String, Object>> carryover = new ArrayList<>();
        for (TaskView t : d.carryoverRanking()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("taskId", t.id());
            row.put("title", t.title());
            row.put("assigneeName", t.assigneeName());
            row.put("assigneeNames", assigneeNames(t));
            row.put("carryoverCount", t.carryoverCount());
            row.put("progress", t.progress());
            row.put("statusName", t.statusName());
            carryover.add(row);
        }
        out.put("carryoverRanking", carryover);
        out.put("generatedAt", Hashes.now());
        return out;
    }

    public String markdown(SessionUser actor, String versionId) {
        ReviewData d = compute(actor, versionId);
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(d.team().name()).append(" · ").append(d.version().name()).append(" 版本复盘\n\n");
        sb.append("> 生成时间：").append(Hashes.now()).append("  \n");
        sb.append("> 版本状态：").append("ARCHIVED".equals(d.version().status()) ? "已归档（只读）" : "进行中")
                .append(d.version().isDefault() ? " · 当前默认版本" : "").append("\n\n");

        int rate = d.effective() == 0 ? 0 : d.done() * 100 / d.effective();
        sb.append("## 一、总体指标\n\n");
        sb.append("| 指标 | 数值 |\n|---|---|\n");
        sb.append("| 任务总数 | ").append(d.total()).append(" |\n");
        sb.append("| 有效任务（剔除已取消） | ").append(d.effective()).append(" |\n");
        sb.append("| 已完成 | ").append(d.done()).append(" |\n");
        sb.append("| 整体完成率 | ").append(rate).append("% |\n");
        sb.append("| 平均进度 | ").append(d.avgProgress()).append("% |\n");
        sb.append("| 阻塞任务 | ").append(d.blocked()).append(" |\n");
        sb.append("| 跨版本延期预警 | ").append(d.warnings()).append(" |\n\n");

        sb.append("## 二、状态分布\n\n| 状态 | 语义分类 | 任务数 |\n|---|---|---|\n");
        Map<String, Long> counts = countByStatus(d.tasks());
        for (TaskStatus s : d.statuses()) {
            long count = counts.getOrDefault(s.id(), 0L);
            if (count == 0 && s.deleted()) {
                continue;
            }
            sb.append("| ").append(s.name()).append(" | ").append(s.category())
                    .append(" | ").append(count).append(" |\n");
        }
        sb.append("\n## 三、成员进展\n\n");
        sb.append("| 成员 | 有效任务 | 已完成 | 平均进度 | 净增进度(pt) | 阻塞 |\n");
        sb.append("|---|---|---|---|---|---|\n");
        for (MemberStats m : d.members()) {
            sb.append("| ").append(m.name()).append(" | ").append(m.taskCount())
                    .append(" | ").append(m.doneCount())
                    .append(" | ").append(m.avgProgress()).append("%")
                    .append(" | ").append(m.netProgress())
                    .append(" | ").append(m.blockedCount()).append(" |\n");
        }
        sb.append("\n## 四、阻塞任务清单\n\n");
        if (d.blockedTasks().isEmpty()) {
            sb.append("暂无阻塞任务。\n");
        } else {
            for (TaskView t : d.blockedTasks()) {
                sb.append("- **").append(t.title()).append("** · 负责人 ").append(assigneeNames(t))
                        .append(" · 进度 ").append(t.progress()).append("%")
                        .append(" · 第 ").append(t.carryoverCount()).append(" 次结转\n");
            }
        }
        sb.append("\n## 五、跨版本延续追踪\n\n");
        if (d.carryoverRanking().isEmpty()) {
            sb.append("暂无跨版本延续任务。\n");
        } else {
            for (TaskView t : d.carryoverRanking()) {
                sb.append("- ").append(t.title()).append(" · ").append(assigneeNames(t))
                        .append(" · 第 ").append(t.carryoverCount()).append(" 次结转")
                        .append(" · 当前进度 ").append(t.progress()).append("%")
                        .append(" · ").append(t.statusName()).append("\n");
            }
        }
        sb.append("\n---\n\n由 WorkMap 自动生成。\n");
        return sb.toString();
    }

    public String csv(SessionUser actor, String versionId) {
        ReviewData d = compute(actor, versionId);
        StringBuilder sb = new StringBuilder("﻿");
        sb.append("任务标题,负责人,当前状态,初始进度,当前进度,跨版本次数,最新备注摘要\r\n");
        for (TaskView t : d.tasks()) {
            String latest = taskDao.latestNoteContent(t.id()).orElse("");
            latest = latest.replace("\r", " ").replace("\n", " ");
            if (latest.length() > 100) {
                latest = latest.substring(0, 100) + "…";
            }
            sb.append(csvField(t.title())).append(',')
                    .append(csvField(assigneeProgressSummary(t))).append(',')
                    .append(csvField(t.statusName())).append(',')
                    .append(t.initialProgress()).append(',')
                    .append(t.progress()).append(',')
                    .append(t.carryoverCount()).append(',')
                    .append(csvField(latest)).append("\r\n");
        }
        return sb.toString();
    }

    private static String assigneeNames(TaskView t) {
        if (t.assignees() == null || t.assignees().isEmpty()) {
            return t.assigneeName();
        }
        List<String> names = t.assignees().stream()
                .filter(a -> a.isActive() && !a.isCancelled())
                .map(TaskAssigneeView::userName)
                .distinct()
                .toList();
        if (names.isEmpty()) {
            names = t.assignees().stream().filter(TaskAssigneeView::isActive)
                    .map(TaskAssigneeView::userName).distinct().toList();
        }
        return String.join("、", names);
    }

    private static String assigneeProgressSummary(TaskView t) {
        if (t.assignees() == null || t.assignees().isEmpty()) {
            return t.assigneeName();
        }
        return t.assignees().stream()
                .filter(a -> a.isActive() && !a.isCancelled())
                .map(a -> a.userName() + "(" + a.progress() + "%)")
                .distinct()
                .reduce((a, b) -> a + "、" + b)
                .orElse(t.assigneeName());
    }

    private static String csvField(String value) {
        if (value == null) {
            return "";
        }
        String escaped = value.replace("\"", "\"\"");
        if (escaped.contains(",") || escaped.contains("\"") || escaped.contains("\n") || escaped.contains("\r")) {
            return "\"" + escaped + "\"";
        }
        return escaped;
    }

    private ReviewData compute(SessionUser actor, String versionId) {
        Version version = versionService.requireVersionForMember(versionId, actor.id());
        Team team = teamService.requireTeam(version.teamId());
        List<TaskView> tasks = taskDao.listViewsByVersion(versionId);
        List<TaskStatus> statuses = statusDao.listByTeam(team.id());

        int total = tasks.size();
        int effective = 0;
        int done = 0;
        int cancelled = 0;
        int blocked = 0;
        int warnings = 0;
        int progressSum = 0;
        List<TaskView> blockedTasks = new ArrayList<>();
        List<TaskView> carryoverRanking = new ArrayList<>();
        Map<String, int[]> memberAgg = new LinkedHashMap<>();
        Map<String, String> memberNames = new LinkedHashMap<>();

        for (TaskView t : tasks) {
            boolean isCancelled = "CANCELLED".equals(t.statusCategory());
            if (isCancelled) {
                cancelled++;
            } else {
                effective++;
                progressSum += t.progress();
                if ("DONE".equals(t.statusCategory())) {
                    done++;
                }
                if ("BLOCKED".equals(t.statusCategory())) {
                    blocked++;
                    blockedTasks.add(t);
                }
                if (t.carryoverCount() >= 2 && !"DONE".equals(t.statusCategory())) {
                    warnings++;
                }
            }
            if (t.carryoverCount() > 0) {
                carryoverRanking.add(t);
            }
            if (t.assignees() != null) {
                for (TaskAssigneeView a : t.assignees()) {
                    if (!a.isActive() || a.isCancelled()) {
                        continue;
                    }
                    int[] agg = memberAgg.computeIfAbsent(a.userId(), k -> new int[5]);
                    memberNames.putIfAbsent(a.userId(), a.userName());
                    agg[0]++;
                    if (a.isDone()) {
                        agg[1]++;
                    }
                    agg[2] += a.progress();
                    agg[3] += a.progress() - a.initialProgress();
                    if ("BLOCKED".equals(a.statusCategory())) {
                        agg[4]++;
                    }
                }
            }
        }

        List<MemberStats> memberStats = new ArrayList<>();
        for (Map.Entry<String, int[]> e : memberAgg.entrySet()) {
            int[] a = e.getValue();
            memberStats.add(new MemberStats(
                    e.getKey(), memberNames.get(e.getKey()),
                    a[0], a[1], a[0] == 0 ? 0 : Math.round((float) a[2] / a[0]),
                    a[3], a[4]
            ));
        }
        memberStats.sort(Comparator.comparingInt(MemberStats::taskCount).reversed());

        carryoverRanking.sort(Comparator.comparingInt(TaskView::carryoverCount).reversed()
                .thenComparing(TaskView::title));

        return new ReviewData(version, team, tasks, statuses, total, effective, done, cancelled,
                blocked, warnings, effective == 0 ? 0 : Math.round((float) progressSum / effective),
                memberStats, blockedTasks, carryoverRanking);
    }

    private static Map<String, Long> countByStatus(List<TaskView> tasks) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (TaskView t : tasks) {
            counts.merge(t.statusId(), 1L, Long::sum);
        }
        return counts;
    }

    private record MemberStats(String userId, String name, int taskCount, int doneCount,
                               int avgProgress, int netProgress, int blockedCount) {
    }

    private record ReviewData(Version version, Team team, List<TaskView> tasks,
                              List<TaskStatus> statuses, int total, int effective, int done,
                              int cancelled, int blocked, int warnings, int avgProgress,
                              List<MemberStats> members, List<TaskView> blockedTasks,
                              List<TaskView> carryoverRanking) {
    }
}