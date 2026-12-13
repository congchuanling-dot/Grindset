package com.grindset.backend.vector;

import com.grindset.backend.common.JudgeMode;
import com.grindset.backend.config.EmbeddingProperties;
import com.grindset.backend.entity.QuestionBank;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 题库文本与 payload 的统一构建器。
 *
 * <p>相似题要的是「题干语义」，所以只拼标题、题干、考点标签和知识点；
 * 参考答案与代码不参与向量，避免答案模板稀释题目语义。</p>
 *
 * <p>建库和查询必须共用这里，否则文本拼接规则漂移会导致召回变差。</p>
 */
@Component
public class QuestionVectorTextBuilder {

    public static final String SOURCE = "question_bank";

    /** 防止个别超长题干撑爆请求；qwen3.7 支持 128K，这里只做兜底 */
    private static final int MAX_TEXT_CHARS = 8000;

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final EmbeddingProperties properties;

    public QuestionVectorTextBuilder(EmbeddingProperties properties) {
        this.properties = properties;
    }

    /** 真正送去 embedding 的文本 */
    public String build(QuestionBank question) {
        StringBuilder text = new StringBuilder(512);
        text.append("标题：").append(blankToEmpty(question.getTitle())).append('\n');
        text.append("题干：").append(cleanContent(question.getContent())).append('\n');

        List<String> keyPoints = nonNull(question.getKeyPoints());
        if (!keyPoints.isEmpty()) {
            text.append(isCoding(question) ? "算法标签：" : "考查要点：")
                    .append(String.join("、", keyPoints)).append('\n');
        }

        List<String> kpNames = nonNull(question.getKpNames());
        if (!kpNames.isEmpty()) {
            text.append("知识点：").append(String.join("、", kpNames)).append('\n');
        }

        String domain = blankToNull(question.getDomain());
        if (domain != null) {
            text.append("领域：").append(domain).append('\n');
        }

        if (isCoding(question)) {
            List<String> tags = nonNull(question.getTags());
            if (!tags.isEmpty()) {
                text.append("题单：").append(String.join("、", tags)).append('\n');
            }
        }

        String result = text.toString().strip();
        return result.length() <= MAX_TEXT_CHARS ? result : result.substring(0, MAX_TEXT_CHARS);
    }

    /** 写入 Qdrant 的元数据；正文不落 payload，MySQL 是唯一事实源 */
    public Map<String, Object> payload(QuestionBank question) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("source", SOURCE);
        payload.put("question_id", question.getId());
        putIfPresent(payload, "title", question.getTitle());
        putIfPresent(payload, "domain", question.getDomain());
        payload.put("type", question.getType() == null ? "" : question.getType().name());
        payload.put("judge_mode", modeOf(question).name());
        payload.put("difficulty", question.getDifficulty() == null ? 2 : question.getDifficulty());
        payload.put("kp_names", nonNull(question.getKpNames()));
        payload.put("tags", nonNull(question.getTags()));
        putIfPresent(payload, "content_hash", question.getContentHash());
        payload.put("model", properties.getModel());
        payload.put("dim", properties.getDimensions());
        if (question.getUpdatedAt() != null) {
            payload.put("updated_at", question.getUpdatedAt().format(TIME_FORMAT));
        }
        return payload;
    }

    public static JudgeMode modeOf(QuestionBank question) {
        return question.getJudgeMode() == null ? JudgeMode.TEXT : question.getJudgeMode();
    }

    private static boolean isCoding(QuestionBank question) {
        return modeOf(question) == JudgeMode.CODING;
    }

    /** 去掉平台说明引用块，压缩多余空行，减少噪声 */
    private static String cleanContent(String content) {
        if (content == null) {
            return "";
        }
        String text = content.replace("\r\n", "\n");
        text = text.replaceAll("(?m)^>\\s*开放式编码.*$", "");
        text = text.replaceAll("\\n{3,}", "\n\n");
        return text.strip();
    }

    private static void putIfPresent(Map<String, Object> payload, String key, String value) {
        String text = blankToNull(value);
        if (text != null) {
            payload.put(key, text);
        }
    }

    private static List<String> nonNull(List<String> values) {
        return values == null ? List.of() : values;
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
