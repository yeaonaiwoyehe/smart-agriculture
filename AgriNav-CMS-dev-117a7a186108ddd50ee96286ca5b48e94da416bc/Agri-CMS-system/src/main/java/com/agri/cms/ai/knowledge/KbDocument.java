package com.agri.cms.ai.knowledge;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDateTime;

/**
 * 制度文档知识表实体（对应表 kb_document，B-18）。
 *
 * 制度文档的唯一维护入口：维护人员直接增改本表记录，
 * 重建索引（POST /knowledge/rebuild）后对 RAG 生效；
 * 表为空或不可用时，加载器回退 classpath 的 knowledge-base.json。
 *
 * @author agrinav
 */
@TableName("kb_document")
public class KbDocument {

    /** 文档编号，如 KB-001，作为 ES 切片主键前缀 */
    @TableId(value = "doc_id", type = IdType.INPUT)
    private String docId;

    private String title;

    /** 分类：作业规范/安全管理/结算制度/异常处理/平台使用 */
    private String category;

    /** 制度出处，用于回答中的来源标注 */
    private String source;

    private String content;

    /** 加载排序，小号在前 */
    private Integer sortOrder;

    /** 1=启用参与 RAG；0=停用 */
    private Short enabled;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updatedTime;

    public String getDocId() {
        return docId;
    }

    public void setDocId(String docId) {
        this.docId = docId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }

    public Short getEnabled() {
        return enabled;
    }

    public void setEnabled(Short enabled) {
        this.enabled = enabled;
    }

    public LocalDateTime getCreatedTime() {
        return createdTime;
    }

    public void setCreatedTime(LocalDateTime createdTime) {
        this.createdTime = createdTime;
    }

    public LocalDateTime getUpdatedTime() {
        return updatedTime;
    }

    public void setUpdatedTime(LocalDateTime updatedTime) {
        this.updatedTime = updatedTime;
    }
}
