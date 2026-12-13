package com.grindset.backend.dto;

import java.util.Map;

/** 新增/修改去重策略。rules 里可以放候选数、阈值、回退策略等。 */
public record DedupPolicyRequest(String name,
                                 String scope,
                                 String scopeValue,
                                 String version,
                                 Boolean enabled,
                                 Map<String, Object> rules) {
}
