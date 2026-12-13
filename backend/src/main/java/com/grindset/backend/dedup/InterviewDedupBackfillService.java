package com.grindset.backend.dedup;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.grindset.backend.dto.DedupBackfillResult;
import com.grindset.backend.entity.InterviewMessage;
import com.grindset.backend.entity.InterviewQuestion;
import com.grindset.backend.entity.InterviewSession;
import com.grindset.backend.mapper.InterviewMessageMapper;
import com.grindset.backend.mapper.InterviewQuestionMapper;
import com.grindset.backend.mapper.InterviewSessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 历史题目回填：把已有面试的主问题正文补进 interview_questions，
 * 再写入用户语义记忆。可分页重复调用，按 questionId 幂等。
 */
@Service
public class InterviewDedupBackfillService {

    private static final Logger log = LoggerFactory.getLogger(InterviewDedupBackfillService.class);

    private final InterviewQuestionMapper questionMapper;
    private final InterviewMessageMapper messageMapper;
    private final InterviewSessionMapper sessionMapper;
    private final InterviewQuestionMemoryService memoryService;

    public InterviewDedupBackfillService(InterviewQuestionMapper questionMapper,
                                         InterviewMessageMapper messageMapper,
                                         InterviewSessionMapper sessionMapper,
                                         InterviewQuestionMemoryService memoryService) {
        this.questionMapper = questionMapper;
        this.messageMapper = messageMapper;
        this.sessionMapper = sessionMapper;
        this.memoryService = memoryService;
    }

    public DedupBackfillResult reindex(Long userId, int limit, boolean force) {
        int max = Math.max(1, Math.min(500, limit));
        QueryWrapper<InterviewQuestion> wrapper = new QueryWrapper<>();
        wrapper.eq("question_type", "VERBAL");
        if (!force) {
            wrapper.and(w -> w.isNull("question_text").or().eq("question_text", ""));
        }
        if (userId != null) {
            List<Long> sessionIds = sessionMapper.selectList(new QueryWrapper<InterviewSession>()
                            .eq("user_id", userId)
                            .select("id"))
                    .stream().map(InterviewSession::getId).toList();
            if (sessionIds.isEmpty()) {
                return new DedupBackfillResult(0, 0);
            }
            wrapper.in("session_id", sessionIds);
        }
        wrapper.orderByDesc("created_at").last("LIMIT " + max);

        int processed = 0;
        int skipped = 0;
        for (InterviewQuestion question : questionMapper.selectList(wrapper)) {
            try {
                String text = question.getQuestionText();
                if (text == null || text.isBlank()) {
                    InterviewMessage message = messageMapper.selectOne(
                            new QueryWrapper<InterviewMessage>()
                                    .eq("question_id", question.getId())
                                    .eq("type", "QUESTION")
                                    .orderByAsc("seq")
                                    .last("LIMIT 1"));
                    if (message == null || message.getContent() == null
                            || message.getContent().isBlank()) {
                        skipped++;
                        continue;
                    }
                    text = message.getContent();
                    InterviewQuestion patch = new InterviewQuestion();
                    patch.setId(question.getId());
                    patch.setQuestionText(text);
                    questionMapper.updateById(patch);
                    question.setQuestionText(text);
                }

                InterviewSession session = sessionMapper.selectById(question.getSessionId());
                if (session == null) {
                    skipped++;
                    continue;
                }
                memoryService.index(question, text, session.getUserId());
                processed++;
            } catch (Exception e) {
                skipped++;
                log.warn("历史题目回填失败 questionId={} reason={}",
                        question.getId(), e.getMessage());
            }
        }
        return new DedupBackfillResult(processed, skipped);
    }
}
