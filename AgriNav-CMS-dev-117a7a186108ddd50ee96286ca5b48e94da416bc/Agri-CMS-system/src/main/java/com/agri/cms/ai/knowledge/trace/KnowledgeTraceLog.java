package com.agri.cms.ai.knowledge.trace;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;

/**
 * 知识问答检索追溯记录（对应表 agent_knowledge_log）。
 *
 * 一行代表一次"制度知识问答"的检索过程：谁、在什么时候、问了什么、
 * 命中了哪些切片（含切片 ID、文档编号、分数、名次）、哪些切片因低于
 * 相关性阈值被丢弃、模型最终是否判定可答、回答引用了几篇文档、耗时多少。
 *
 * 与 {@link com.agri.cms.ai.audit.AgentAuditLog} 的分工：审计日志记录
 * 指令与工具调用，本表记录 RAG 检索证据，二者通过用户与时间关联。
 *
 * @author agrinav
 */
@TableName("agent_knowledge_log")
public class KnowledgeTraceLog {

    @TableId(value = "id", type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String userId;

    private String userName;

    private String nickName;

    /** 用户原始提问 */
    private String question;

    /** 是否命中切片：1=命中，0=未命中（零召回或全部低于阈值） */
    private Integer hit;

    /** 模型是否判定资料足以回答：1=可答，0=不可答，null=未走到判定（如模型异常） */
    private Integer answerable;

    /** 本次生效的返回条数上限 */
    private Integer topK;

    /** RRF 融合后进入重排的候选数量 */
    private Integer candidateCount;

    /** 最终保留的切片数量 */
    private Integer hitCount;

    /** 是否成功应用重排：1=是，0=退化为 RRF 名次 */
    private Integer rerankApplied;

    /** 命中明细 JSON：[{id,docId,chunkNo,title,source,score,rank}] */
    private String hitDetail;

    /** 被相关性阈值丢弃的明细 JSON，结构同上 */
    private String droppedDetail;

    /** 回答中展示的来源标注（文档出处，顿号分隔） */
    private String sourceLabel;

    /** 本轮检索 + 生成耗时（毫秒） */
    private Long costMs;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getNickName() {
        return nickName;
    }

    public void setNickName(String nickName) {
        this.nickName = nickName;
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public Integer getHit() {
        return hit;
    }

    public void setHit(Integer hit) {
        this.hit = hit;
    }

    public Integer getAnswerable() {
        return answerable;
    }

    public void setAnswerable(Integer answerable) {
        this.answerable = answerable;
    }

    public Integer getTopK() {
        return topK;
    }

    public void setTopK(Integer topK) {
        this.topK = topK;
    }

    public Integer getCandidateCount() {
        return candidateCount;
    }

    public void setCandidateCount(Integer candidateCount) {
        this.candidateCount = candidateCount;
    }

    public Integer getHitCount() {
        return hitCount;
    }

    public void setHitCount(Integer hitCount) {
        this.hitCount = hitCount;
    }

    public Integer getRerankApplied() {
        return rerankApplied;
    }

    public void setRerankApplied(Integer rerankApplied) {
        this.rerankApplied = rerankApplied;
    }

    public String getHitDetail() {
        return hitDetail;
    }

    public void setHitDetail(String hitDetail) {
        this.hitDetail = hitDetail;
    }

    public String getDroppedDetail() {
        return droppedDetail;
    }

    public void setDroppedDetail(String droppedDetail) {
        this.droppedDetail = droppedDetail;
    }

    public String getSourceLabel() {
        return sourceLabel;
    }

    public void setSourceLabel(String sourceLabel) {
        this.sourceLabel = sourceLabel;
    }

    public Long getCostMs() {
        return costMs;
    }

    public void setCostMs(Long costMs) {
        this.costMs = costMs;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }
}
