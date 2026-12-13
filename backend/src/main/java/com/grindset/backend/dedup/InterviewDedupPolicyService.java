package com.grindset.backend.dedup;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grindset.backend.common.BizException;
import com.grindset.backend.common.ErrorCode;
import com.grindset.backend.common.SnowflakeIdGenerator;
import com.grindset.backend.config.InterviewDedupProperties;
import com.grindset.backend.dto.DedupPolicyRequest;
import com.grindset.backend.dto.DedupPolicyView;
import com.grindset.backend.entity.InterviewDedupPolicy;
import com.grindset.backend.mapper.InterviewDedupPolicyMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 去重策略：USER > POSITION > COMPETENCY > GLOBAL 依次取最新启用策略。
 * 策略按需查库，改完即时生效；没有策略时回落 application.yml 默认值。
 */
@Service
public class InterviewDedupPolicyService {

    private static final Logger log = LoggerFactory.getLogger(InterviewDedupPolicyService.class);
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<String> SCOPES =
            Set.of("GLOBAL", "USER", "POSITION", "COMPETENCY");

    private final InterviewDedupPolicyMapper policyMapper;
    private final InterviewDedupProperties properties;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;

    public InterviewDedupPolicyService(InterviewDedupPolicyMapper policyMapper,
                                       InterviewDedupProperties properties,
                                       SnowflakeIdGenerator idGenerator,
                                       ObjectMapper objectMapper) {
        this.policyMapper = policyMapper;
        this.properties = properties;
        this.idGenerator = idGenerator;
        this.objectMapper = objectMapper;
    }

    /** 按优先级解析当前用户/岗位/能力项生效的策略 */
    public DedupPolicy resolve(long userId, String position, String competency) {
        DedupPolicy defaults = defaults();
        InterviewDedupPolicy row = find("USER", String.valueOf(userId));
        if (row == null) {
            row = find("POSITION", position);
        }
        if (row == null) {
            row = find("COMPETENCY", competency);
        }
        if (row == null) {
            row = find("GLOBAL", null);
        }
        if (row == null) {
            return defaults;
        }
        return DedupPolicy.from(parseRules(row.getRulesJson()), defaults,
                row.getName(), row.getVersion());
    }

    public List<DedupPolicyView> list() {
        QueryWrapper<InterviewDedupPolicy> wrapper = new QueryWrapper<>();
        wrapper.orderByAsc("scope").orderByDesc("updated_at");
        return policyMapper.selectList(wrapper).stream().map(this::toView).toList();
    }

    public DedupPolicyView create(DedupPolicyRequest request) {
        validate(request);
        LocalDateTime now = LocalDateTime.now();
        InterviewDedupPolicy entity = new InterviewDedupPolicy();
        entity.setId(idGenerator.nextId());
        entity.setName(request.name().strip());
        entity.setScope(request.scope().strip().toUpperCase());
        entity.setScopeValue(blankToNull(request.scopeValue()));
        entity.setRulesJson(writeRules(request.rules()));
        entity.setVersion(version(request.version()));
        entity.setEnabled(Boolean.FALSE.equals(request.enabled()) ? 0 : 1);
        entity.setEffectiveFrom(now);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        policyMapper.insert(entity);
        return toView(entity);
    }

    public DedupPolicyView update(long id, DedupPolicyRequest request) {
        InterviewDedupPolicy entity = policyMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "策略不存在");
        }
        validate(request);
        entity.setName(request.name().strip());
        entity.setScope(request.scope().strip().toUpperCase());
        entity.setScopeValue(blankToNull(request.scopeValue()));
        entity.setRulesJson(writeRules(request.rules()));
        if (request.version() != null && !request.version().isBlank()) {
            entity.setVersion(request.version().strip());
        }
        if (request.enabled() != null) {
            entity.setEnabled(request.enabled() ? 1 : 0);
        }
        entity.setUpdatedAt(LocalDateTime.now());
        policyMapper.updateById(entity);
        return toView(entity);
    }

    private InterviewDedupPolicy find(String scope, String scopeValue) {
        if (!"GLOBAL".equals(scope) && (scopeValue == null || scopeValue.isBlank())) {
            return null;
        }
        QueryWrapper<InterviewDedupPolicy> wrapper = new QueryWrapper<>();
        wrapper.eq("enabled", 1).eq("scope", scope);
        if ("GLOBAL".equals(scope)) {
            wrapper.and(w -> w.isNull("scope_value").or().eq("scope_value", ""));
        } else {
            wrapper.eq("scope_value", scopeValue);
        }
        wrapper.orderByDesc("updated_at").last("LIMIT 1");
        return policyMapper.selectOne(wrapper);
    }

    private DedupPolicy defaults() {
        return new DedupPolicy("default", "default",
                3, 1,
                properties.getHistoryLimit(), properties.getCheckLimit(),
                properties.getHardRejectSimilarity(), properties.getSoftRejectSimilarity(),
                properties.getRecentDays(), properties.getHighScore(), properties.getLowScore(),
                "LOWEST_SIMILARITY");
    }

    private Map<String, Object> parseRules(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("去重策略 JSON 解析失败,使用默认值", e);
            return Map.of();
        }
    }

    private String writeRules(Map<String, Object> rules) {
        try {
            return objectMapper.writeValueAsString(rules == null ? Map.of() : rules);
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "策略规则不合法");
        }
    }

    private void validate(DedupPolicyRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "策略名不能为空");
        }
        String scope = request.scope() == null ? "" : request.scope().strip().toUpperCase();
        if (!SCOPES.contains(scope)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "策略范围必须是 GLOBAL/USER/POSITION/COMPETENCY");
        }
        if (!"GLOBAL".equals(scope)
                && (request.scopeValue() == null || request.scopeValue().isBlank())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该策略范围必须提供 scopeValue");
        }
        if (request.rules() == null || request.rules().isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "策略规则不能为空");
        }
    }

    private DedupPolicyView toView(InterviewDedupPolicy entity) {
        Map<String, Object> rules = new LinkedHashMap<>(parseRules(entity.getRulesJson()));
        return new DedupPolicyView(
                String.valueOf(entity.getId()),
                entity.getName(),
                entity.getScope(),
                entity.getScopeValue(),
                entity.getVersion(),
                entity.getEnabled() != null && entity.getEnabled() == 1,
                rules,
                format(entity.getEffectiveFrom()),
                format(entity.getUpdatedAt()));
    }

    private static String version(String version) {
        return version == null || version.isBlank()
                ? "v" + System.currentTimeMillis() : version.strip();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String format(LocalDateTime time) {
        return time == null ? null : time.format(TIME_FORMAT);
    }
}
