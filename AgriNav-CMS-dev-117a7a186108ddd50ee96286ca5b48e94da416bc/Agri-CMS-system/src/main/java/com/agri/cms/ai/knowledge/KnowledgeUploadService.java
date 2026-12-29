package com.agri.cms.ai.knowledge;

import com.agri.cms.ai.knowledge.mapper.KbDocumentMapper;
import com.agri.cms.common.exception.ServiceException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * 知识库文档上传：解析 txt/md/docx/doc/pdf 正文，写入 kb_document 并增量同步 ES/pgvector 索引。
 *
 * 只新增文档，不覆盖已有 docId；编号沿用 KB-001 起的数字序列。
 * 索引写入失败时文档已保存在 kb_document，管理员可重建知识库补齐索引。
 */
@Service
public class KnowledgeUploadService {

    public static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final int MAX_CHARS = 300_000;
    private static final String[] ACCEPTED = {".txt", ".md", ".markdown", ".docx", ".doc", ".pdf"};

    private final KbDocumentMapper mapper;
    private final KnowledgeIndexService indexService;

    public KnowledgeUploadService(KbDocumentMapper mapper, KnowledgeIndexService indexService) {
        this.mapper = mapper;
        this.indexService = indexService;
    }

    public synchronized UploadResult upload(MultipartFile file, String title, String category, String source) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要上传的文档");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("文档不能超过 10MB");
        }
        String original = stripPath(file.getOriginalFilename());
        String ext = extension(original);
        if (!accepted(ext)) {
            throw new IllegalArgumentException("仅支持 " + String.join(" / ", ACCEPTED) + " 格式的文档");
        }

        String text;
        try {
            text = clean(extract(file, ext));
        } catch (IllegalArgumentException invalid) {
            throw invalid;
        } catch (Exception failure) {
            String reason = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            throw new IllegalArgumentException("文档解析失败，请确认文件未损坏/未加密：" + reason);
        }
        if (text.length() < 10) {
            throw new IllegalArgumentException("未解析到有效正文（至少 10 个字）；扫描版 PDF 请先做 OCR 或改用可复制文字的文档");
        }
        if (text.length() > MAX_CHARS) {
            throw new IllegalArgumentException("文档正文超过 30 万字，请拆分后分次上传");
        }

        String finalTitle = trim(title);
        if (finalTitle.isEmpty()) finalTitle = stripExtension(original);
        if (finalTitle.isEmpty()) finalTitle = "未命名文档";
        if (finalTitle.length() > 100) {
            throw new IllegalArgumentException("文档标题不能超过 100 个字符");
        }
        String finalCategory = trim(category);
        if (finalCategory.isEmpty()) finalCategory = "平台使用";
        if (finalCategory.length() > 30) {
            throw new IllegalArgumentException("知识分类不能超过 30 个字符");
        }
        String finalSource = trim(source);
        if (finalSource.isEmpty()) finalSource = "上传文档";
        if (finalSource.length() > 120) {
            throw new IllegalArgumentException("来源说明不能超过 120 个字符");
        }

        String docId = String.format("KB-%03d", mapper.nextKbNumber());
        KbDocument document = new KbDocument();
        document.setDocId(docId);
        document.setTitle(finalTitle);
        document.setCategory(finalCategory);
        document.setSource(finalSource);
        document.setContent(text);
        document.setSortOrder(mapper.nextSortOrder());
        document.setEnabled((short) 1);
        LocalDateTime now = LocalDateTime.now();
        document.setCreatedTime(now);
        document.setUpdatedTime(now);
        if (mapper.insert(document) != 1) {
            throw new ServiceException("知识文档保存失败");
        }

        try {
            indexService.indexDocument(document);
        } catch (Exception failure) {
            throw new ServiceException("文档已保存到知识文档表，但索引写入失败；请稍后重试或在知识库重建索引");
        }
        return new UploadResult(docId, finalTitle, finalCategory, finalSource,
                text.length(), ext, original);
    }

    public static boolean accepted(String ext) {
        for (String allowed : ACCEPTED) {
            if (allowed.equals("." + ext)) return true;
        }
        return false;
    }

    private String extract(MultipartFile file, String ext) throws Exception {
        switch (ext) {
            case "txt":
            case "md":
            case "markdown":
                return decode(file.getBytes());
            case "docx":
                try (InputStream in = file.getInputStream();
                     XWPFDocument document = new XWPFDocument(in);
                     XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
                    return extractor.getText();
                }
            case "doc":
                try (InputStream in = file.getInputStream();
                     HWPFDocument document = new HWPFDocument(in);
                     WordExtractor extractor = new WordExtractor(document)) {
                    return extractor.getText();
                }
            case "pdf":
                try (InputStream in = file.getInputStream();
                     PDDocument document = PDDocument.load(in)) {
                    PDFTextStripper stripper = new PDFTextStripper();
                    stripper.setSortByPosition(true);
                    return stripper.getText(document);
                }
            default:
                throw new IllegalArgumentException("不支持的文档格式：" + ext);
        }
    }

    /** 优先按 UTF-8 解码，失败则按 GB18030（兼容 Windows 下保存的中文 txt）。 */
    private String decode(byte[] bytes) {
        int offset = 0;
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            offset = 3;
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                    .toString();
        } catch (CharacterCodingException invalidUtf8) {
            return new String(bytes, offset, bytes.length - offset, Charset.forName("GB18030"));
        }
    }

    private String clean(String raw) {
        if (raw == null) return "";
        return raw.replace("\uFEFF", "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]", "")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    private String stripPath(String name) {
        if (name == null) return "";
        String normalized = name.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        return trim(slash >= 0 ? normalized.substring(slash + 1) : normalized);
    }

    private String extension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String stripExtension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return trim(dot > 0 ? name.substring(0, dot) : name);
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    public record UploadResult(String docId, String title, String category, String source,
                               int chars, String format, String fileName) {
    }
}
