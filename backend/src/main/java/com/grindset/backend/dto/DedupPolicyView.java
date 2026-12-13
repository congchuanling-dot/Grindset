package com.grindset.backend.dto;

import java.util.Map;

/** 管理端策略视图。rules 为可扩展的规则 Map，避免每加一个阈值就改 DTO。 */
public record DedupPolicyView(String id,
                              String name,
                              String scope,
                              String scopeValue,
                              String version,
                              boolean enabled,
                              Map<String, Object> rules,
                              String effectiveFrom,
                              String updatedAt) {
}
