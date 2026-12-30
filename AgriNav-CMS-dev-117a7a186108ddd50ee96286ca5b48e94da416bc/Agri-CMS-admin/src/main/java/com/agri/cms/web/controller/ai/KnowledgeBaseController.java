package com.agri.cms.web.controller.ai;

import com.agri.cms.ai.knowledge.FaqIndexService;
import com.agri.cms.ai.knowledge.KnowledgeDocument;
import com.agri.cms.ai.knowledge.KnowledgeIndexService;
import com.agri.cms.ai.knowledge.KnowledgeQaService;
import com.agri.cms.ai.knowledge.KnowledgeRetrievalService;
import com.agri.cms.ai.knowledge.KnowledgeUploadService;
import com.agri.cms.ai.knowledge.trace.KnowledgeTraceService;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 知识库管理接口（A-08 RAG）。
 *
 * 提供知识库切片列表、统计、检索测试、问答测试与索引重建。
 *
 * @author agrinav
 */
@RestController
@RequestMapping("/knowledge")
@Tag(name = "知识库管理")
public class KnowledgeBaseController extends BaseController {

    private final KnowledgeIndexService indexService;
    private final KnowledgeRetrievalService retrievalService;
    private final KnowledgeQaService knowledgeQaService;
      private final FaqIndexService faqIndexService;
      private final KnowledgeTraceService traceService;
      private final KnowledgeUploadService uploadService;

    public KnowledgeBaseController(KnowledgeIndexService indexService,
                                   KnowledgeRetrievalService retrievalService,
                                     KnowledgeQaService knowledgeQaService,
                                     FaqIndexService faqIndexService,
                                     KnowledgeTraceService traceService,
                                     KnowledgeUploadService uploadService) {
        this.indexService = indexService;
        this.retrievalService = retrievalService;
        this.knowledgeQaService = knowledgeQaService;
          this.faqIndexService = faqIndexService;
          this.traceService = traceService;
          this.uploadService = uploadService;
      }

      @Operation(summary = "上传知识文档（txt/md/docx/doc/pdf，自动解析并切片加入知识库）")
      @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
      @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
      public AjaxResult upload(@RequestParam("file") MultipartFile file,
                               @RequestParam(required = false) String title,
                               @RequestParam(required = false) String category,
                               @RequestParam(required = false) String source) {
          try {
              return AjaxResult.success("文档已上传并加入知识库",
                      uploadService.upload(file, title, category, source));
          } catch (IllegalArgumentException invalid) {
              return AjaxResult.error(invalid.getMessage());
          }
      }

    @Operation(summary = "知识库统计")
    @GetMapping("/stats")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult stats() throws Exception {
        return AjaxResult.success("切片总数", indexService.count());
    }

    @Operation(summary = "全部知识切片列表")
    @GetMapping("/list")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult list() throws Exception {
        return success(indexService.listAll());
    }

    @Operation(summary = "检索测试（返回命中切片）")
    @GetMapping("/search")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult search(@RequestParam String question,
                             @RequestParam(defaultValue = "4") Integer topK) {
        List<KnowledgeDocument> docs = retrievalService.retrieve(question, topK);
        return success(docs);
    }

    @Operation(summary = "知识问答测试（检索+生成）")
    @GetMapping("/ask")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult ask(@RequestParam String question) {
        return success(knowledgeQaService.answer(question));
    }

    @Operation(summary = "知识问答检索追溯（最近记录，管理员）")
    @GetMapping("/trace")
    @PreAuthorize("@ss.hasRole('admin')")
    public AjaxResult trace(@RequestParam(defaultValue = "20") Integer limit,
                            @RequestParam(required = false) Integer onlyMiss) {
        return success(traceService.latest(limit, onlyMiss != null && onlyMiss == 1));
    }

    @Operation(summary = "常见问题话术列表")
    @GetMapping("/faq/list")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult faqList() throws Exception {
        return success(faqIndexService.listAll());
    }

    @Operation(summary = "重建常见问题话术（管理员）")
    @PreAuthorize("@ss.hasRole('admin')")
    @PostMapping("/faq/rebuild")
    public AjaxResult faqRebuild() throws Exception {
        long count = faqIndexService.rebuild();
        return AjaxResult.success("常见问题话术重建完成，共 " + count + " 条", count);
    }

    @Operation(summary = "重建知识库索引（管理员）")
    @PreAuthorize("@ss.hasRole('admin')")
    @PostMapping("/rebuild")
    public AjaxResult rebuild() throws Exception {
        long count = indexService.rebuild();
        return AjaxResult.success("知识库重建完成，共写入 " + count + " 个切片", count);
    }
}
