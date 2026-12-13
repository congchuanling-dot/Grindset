package com.grindset.backend.dto;

import java.util.List;

/**
 * 题库相似题结果项。id 用字符串返回，避免前端 Number 精度丢失。
 */
public record SimilarQuestionItem(String id, String title, String domain, String type,
                                  String judgeMode, int difficulty, List<String> kpNames,
                                  List<String> sharedKpNames, double score, String reason) {
}
