package com.grindset.backend.dto;

import java.util.List;

/** 通用分页结果。 */
public record PageResult<T>(List<T> items, long total, int page, int size) {
}
