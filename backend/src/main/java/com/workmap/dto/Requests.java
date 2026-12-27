package com.workmap.dto;

import java.util.List;
import java.util.Map;

/** 所有 API 请求体契约集中定义。 */
public final class Requests {

    private Requests() {
    }

    public record Login(String username, String password) {
    }

    public record Setup(String username, String displayName, String password) {
    }

    public record ChangePassword(String currentPassword, String newPassword) {
    }

    public record InviteRegister(String username, String displayName, String password) {
    }

    public record ResetPassword(String newPassword) {
    }

    public record CreateTeam(String name, String description) {
    }

    public record PatchTeam(String name, String description) {
    }

    public record AddMember(String userId, String role) {
    }

    public record PatchMember(String role) {
    }

    public record CreateStatus(String name, String color, String category, Integer sortOrder) {
    }

    public record PatchStatus(String name, String color, String category, Integer sortOrder, Integer lockVersion) {
    }

    public record CreateVersion(String name, Boolean setDefault, List<String> carryoverTaskIds,
                                Map<String, String> reassignments,
                                Map<String, Map<String, String>> assigneeReassignments,
                                Boolean resetProgress) {
    }

    public record SetDefault(Integer lockVersion) {
    }

    public record VersionStatus(String status, Integer lockVersion) {
    }

    public record CreateTask(String title, String description, String assigneeId,
                             List<String> assigneeIds, String statusId) {
    }

    public record PatchTask(String title, String description, Integer lockVersion) {
    }

    public record UpdateAssignees(List<String> assigneeIds, Integer lockVersion) {
    }

    public record UpdateProgress(Integer progress, String statusId, String note,
                                 Integer lockVersion, String assigneeId) {
    }

    public record CreateNote(String content) {
    }

    public record SetAcceptance(String acceptanceAt, Integer lockVersion) {
    }

    public record ExtendAcceptance(String acceptanceAt, String reason, Integer lockVersion) {
    }

    public record ReadNotifications(List<String> ids, String taskId, Boolean all) {
    }

    public record CreateUser(String username, String displayName, String accountLevel) {
    }

    public record UpdateAccountLevel(String accountLevel) {
    }

    public record CreateTeamForAdmin(String name, String description, String managerUserId) {
    }

    public record CreateInvite(Integer expiresInHours, Integer maxUses, String bindTeamId, String bindRole) {
    }

    public record DisableUser(Map<String, String> managerReplacements, List<String> archiveTeamIds) {
    }

    public record TransferManager(String userId) {
    }

    public record TeamArchive(String status) {
    }

    public record SettingsPatch(Map<String, String> settings) {
    }

    public record ConfirmRestore(String fileName, String confirmation) {
    }
}