package com.agri.cms.ai.learning;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;

/**
 * RAG 自学习待学习记录（对应表 agent_learning_pending）。
 *
 * 一行代表一个被反复问到、但知识库未命中的问题。机手提问未命中时
 * 归一化去重后落到这里并累加频次；随后由大模型生成标准问答草稿，
 * 管理员人工审核通过后写入知识库，形成「收集 - 生成 - 审核 - 入库」闭环。
 *
 * 状态流转：{@link #STATUS_PENDING} → {@link #STATUS_DRAFTED}
 * → {@link #STATUS_APPROVED}（入库）或 {@link #STATUS_REJECTED}（驳回）。
 *
 * @author agrinav
 */
@TableName("agent_learning_pending")
public class AgentLearningPending {

    /** 待处理：刚收集、尚未生成草稿 */
    public static final String STATUS_PENDING = "PENDING";
    /** 已生成草稿、等待人工审核 */
    public static final String STATUS_DRAFTED = "DRAFTED";
    /** 审核通过、已写入知识库 */
    public static final String STATUS_APPROVED = "APPROVED";
    /** 审核驳回、不入库 */
    public static final String STATUS_REJECTED = "REJECTED";

    @TableId(value = "id", type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    /** 机手提问原文（未命中问题） */
    private String question;

    /** 归一化问题键（MD5），用于去重与唯一约束 */
    private String questionKey;

    /** 累计被提问次数 */
    private Integer askCount;

    /** 处理状态，取值见本类 STATUS_* 常量 */
    private String status;

    /** 大模型生成的标准问题草稿 */
    private String draftQuestion;

    /** 大模型生成的标准答案草稿 */
    private String draftAnswer;

    /** 大模型建议的知识分类 */
    private String draftCategory;

    /** 审核通过入库后分配的知识编号，如 KB-AL-001 */
    private String docId;

    /** 最近一次提问该问题的用户编号 */
    private String lastUserId;

    /** 审核人用户名 */
    private String reviewBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime reviewTime;

    /** 审核备注或驳回原因 */
    private String reviewRemark;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public String getQuestionKey() {
        return questionKey;
    }

    public void setQuestionKey(String questionKey) {
        this.questionKey = questionKey;
    }

    public Integer getAskCount() {
        return askCount;
    }

    public void setAskCount(Integer askCount) {
        this.askCount = askCount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDraftQuestion() {
        return draftQuestion;
    }

    public void setDraftQuestion(String draftQuestion) {
        this.draftQuestion = draftQuestion;
    }

    public String getDraftAnswer() {
        return draftAnswer;
    }

    public void setDraftAnswer(String draftAnswer) {
        this.draftAnswer = draftAnswer;
    }

    public String getDraftCategory() {
        return draftCategory;
    }

    public void setDraftCategory(String draftCategory) {
        this.draftCategory = draftCategory;
    }

    public String getDocId() {
        return docId;
    }

    public void setDocId(String docId) {
        this.docId = docId;
    }

    public String getLastUserId() {
        return lastUserId;
    }

    public void setLastUserId(String lastUserId) {
        this.lastUserId = lastUserId;
    }

    public String getReviewBy() {
        return reviewBy;
    }

    public void setReviewBy(String reviewBy) {
        this.reviewBy = reviewBy;
    }

    public LocalDateTime getReviewTime() {
        return reviewTime;
    }

    public void setReviewTime(LocalDateTime reviewTime) {
        this.reviewTime = reviewTime;
    }

    public String getReviewRemark() {
        return reviewRemark;
    }

    public void setReviewRemark(String reviewRemark) {
        this.reviewRemark = reviewRemark;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }
}
