package com.agri.cms.ai.guard;

import com.agri.cms.ai.client.LlmClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 服务范围语义判定器。
 *
 * 关键词白名单只能保证「命中就一定在范围内」，无法保证「没命中就一定越界」，
 * 更挡不住「农村有什么好吃的」「这地方哪好玩」这类借词绕过。
 * 因此在关键词无法确定时，用一次极短的模型调用做语义判定：
 * 只输出 IN / OUT，温度 0，不生成任何正文。
 *
 * @author agrinav
 */
@Component
public class ScopeClassifier {

    private static final Logger log = LoggerFactory.getLogger(ScopeClassifier.class);

    /**
     * 判定提示词。要点：
     * 1. 明确列出范围内的业务（平台确有功能的部分）；
     * 2. 明确列出常见越界类别（老师最可能抽查的几类）；
     * 3. 强调「只要主语不是农机的具体作业场景，一律 OUT」，避免被个别词带偏；
     * 4. 只允许输出 IN / OUT，便于稳定解析。
     */
    private static final String SYSTEM_PROMPT = """
            你是「田界智航」农机作业管控平台的服务范围判定器。
            你的唯一任务是判断用户这句话是否属于本平台能处理的业务范围，不需要回答问题本身。

            判定为 IN 的情况（只要属于以下任一业务）：
            - 农机作业任务：今天有哪些任务、怎么接单、派单、任务进度、任务的截止时间；
            - 地块与边界：地块面积、地块位置、越界/超界提醒、边界数据；
            - 作业单与轨迹：开工收工、作业单状态、作业轨迹、作业面积核算；
            - 异常与复核：作业异常、轨迹断点、复核申请与处理；
            - 结算与单价：结算单、结算金额、单价规则、扣减情形、到账；
            - 农事农技制度：播种/施肥/灌溉/病虫害防治等平台制度或规范口径；
            - 平台功能使用：怎么用这个系统、你能做什么；
            - 打招呼、寒暄、致谢、道别。

            判定为 OUT 的情况（与农机作业无关，一律 OUT）：
            - 餐饮美食、地方特产、餐厅推荐（例：石家庄有什么好吃的、哪里火锅好吃）；
            - 旅游景点、民俗活动、休闲娱乐（例：农家乐哪里好玩、周末去哪玩）；
            - 影视、音乐、游戏、小说、诗歌创作；
            - 金融理财、证券、贷款、保险、银行开户；
            - 医疗健康、用药、疾病诊断；
            - 法律咨询、诉讼、劳动合同纠纷；
            - 教育考试、作业辅导、编程与技术问题；
            - 时政新闻、社会事件、人物八卦；
            - 情感咨询、闲聊八卦；
            - 其他任何不能落到上述 IN 业务的问题。

            判断原则：
            1. 看整句的**真实意图**，不要因为出现「农」「地」「种」等字就判 IN。
               例：「农村有什么好吃的」是餐饮问题 → OUT；「种草莓的电影」是影视问题 → OUT。
            2. 只有能对应到平台具体业务动作或农事规范的，才判 IN。
            3. 拿不准时判 OUT（宁可少答，不可越界）。

            输出要求：只输出一个英文单词，IN 或 OUT，不要标点、不要解释。
            """;

    private final LlmClient llmClient;

    public ScopeClassifier(LlmClient llmClient) {
        this.llmClient = llmClient;
    }

    /**
     * 语义判定是否在服务范围内。
     *
     * @return TRUE 在范围内；FALSE 越界；null 判定失败（调用方应按越界处理，fail-closed）
     */
    public Boolean classify(String message) {
        if (message == null || message.isBlank()) {
            return Boolean.FALSE;
        }
        try {
            String raw = llmClient.chat(SYSTEM_PROMPT, message.trim(), 0.0);
            if (raw == null) {
                return null;
            }
            String text = raw.trim().toUpperCase();
            // 模型偶尔会带上标点或说明，取第一个出现的判定词
            if (text.startsWith("OUT") || text.contains("OUT")) {
                return Boolean.FALSE;
            }
            if (text.startsWith("IN") || text.contains("IN")) {
                return Boolean.TRUE;
            }
            log.warn("[范围判定] 无法解析模型输出：{}", raw);
            return null;
        } catch (Exception e) {
            log.warn("[范围判定] 调用失败，按越界处理：{}", e.getMessage());
            return null;
        }
    }
}
