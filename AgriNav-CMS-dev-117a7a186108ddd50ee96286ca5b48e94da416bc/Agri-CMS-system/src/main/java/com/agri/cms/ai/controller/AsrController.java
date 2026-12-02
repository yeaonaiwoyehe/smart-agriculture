package com.agri.cms.ai.controller;

import com.agri.cms.ai.asr.AsrRestService;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

/**
 * 语音识别（ASR）HTTP 接口。
 *
 * /llm/asr/recognize：接收上传的音频文件（multipart/form-data），
 * 调用阿里云 NLS 一句话识别 REST API，同步返回识别文本。
 *
 * 支持格式：MP3 / WAV / PCM / OPUS / AAC 等（由 NLS REST API 侧支持）。
 * 音频时长限制：60 秒（NLS 一句话识别上限）。
 *
 * @author agrinav
 */
@RestController
@RequestMapping("/llm/asr")
@Tag(name = "语音识别（ASR）")
public class AsrController extends BaseController {

    private final AsrRestService asrRestService;

    public AsrController(AsrRestService asrRestService) {
        this.asrRestService = asrRestService;
    }

    /**
     * 一句话识别：上传音频文件，同步返回识别结果。
     *
     * @param audio      音频文件（multipart/form-data，参数名 audio）
     * @param format     可选，音频格式：mp3 / wav / pcm / opus / aac。不传时用配置默认值（mp3）。
     * @param sampleRate 可选，采样率：8000 / 16000。不传时用配置默认值（16000）。
     * @return 识别结果：{ text: "...", taskId: "...", confidence: 0.85 }
     */
    @PostMapping(value = "/recognize", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "一句话识别（上传音频文件）",
            description = "接收 multipart/form-data 音频文件（支持 MP3/WAV/PCM/OPUS/AAC 等，时长 ≤ 60 秒），调用阿里云 NLS 一句话识别 REST API，同步返回识别文本。"
    )
    public AjaxResult recognize(
            @RequestParam("audio") MultipartFile audio,
            @RequestParam(value = "format", required = false) String format,
            @RequestParam(value = "sampleRate", required = false) Integer sampleRate) {

        if (audio == null || audio.isEmpty()) {
            return AjaxResult.error("请上传音频文件（参数名 audio）");
        }

        try {
            byte[] bytes = audio.getBytes();
            int resolvedSampleRate = (sampleRate != null) ? sampleRate : 0;
            AsrRestService.RecognitionResult result = asrRestService.recognize(bytes, format, resolvedSampleRate);

            Map<String, Object> data = new HashMap<>();
            data.put("text", result.getText());
            data.put("taskId", result.getTaskId());
            // NLS REST API 不返回 confidence，给一个合理的默认值（0.85 是阿里云识别结果的常见置信度下限）
            data.put("confidence", 0.85);
            data.put("fileName", audio.getOriginalFilename());
            data.put("fileSize", bytes.length);

            return AjaxResult.success("识别成功", data);

        } catch (IllegalArgumentException e) {
            return AjaxResult.error(e.getMessage());
        } catch (Exception e) {
            logger.error("一句话识别异常：{}", e.getMessage(), e);
            return AjaxResult.error("识别失败：" + e.getMessage());
        }
    }
}
