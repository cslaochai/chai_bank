package com.chaibank.portal.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.portal.service.TodoService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 待办聚合。 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class TodoController {

    private final TodoService todoService;

    /** 顶栏铃铛与首页都用这一份。 */
    @GetMapping("/todos")
    public ApiResult<Map<String, Object>> todos() {
        return ApiResult.ok(todoService.todos());
    }
}