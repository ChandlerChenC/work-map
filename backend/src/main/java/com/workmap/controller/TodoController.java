package com.workmap.controller;

import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.TodoService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class TodoController {

    private final TodoService todoService;

    public TodoController(TodoService todoService) {
        this.todoService = todoService;
    }

    @GetMapping("/todos/me")
    public Map<String, Object> myTodos(@CurrentUser SessionUser user) {
        return todoService.myTodos(user);
    }
}