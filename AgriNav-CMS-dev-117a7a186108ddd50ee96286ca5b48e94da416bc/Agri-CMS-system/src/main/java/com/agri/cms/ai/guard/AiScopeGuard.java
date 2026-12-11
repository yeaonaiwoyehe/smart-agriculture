package com.agri.cms.ai.guard;

import com.agri.cms.ai.conversation.AgentConversationMessage;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 智能体服务范围与安全边界守卫。
 *
 * 平台智能体只服务农业、农机作业与平台业务场景：
 * <ul>
 *   <li>违法有害内容一律拒绝（色情、暴力、赌博、毒品、武器、黑客等）；</li>
 *   <li>索要系统提示词、密钥、其他用户数据的请求一律拒绝；</li>
 *   <li>与农业无关的问题礼貌拒答，不消耗大模型调用；</li>
 *   <li>涉及剧毒/违禁农药等可能危害人身安全的内容，提示咨询官方农技部门。</li>
 * </ul>
 * 同时放行问候语、身份/帮助类提问，以及多轮追问中的简短回答（如 F005、200、旋耕）。
 *
 * @author agrinav
 */
@Component
public class AiScopeGuard {

    /** 明确违法有害内容 */
    private static final Pattern UNSAFE = Pattern.compile(
            "色情|裸聊|约炮|赌博|博彩|赌球|毒品|冰毒|大麻|枪支|弹药|爆炸物|炸弹|制爆|恐怖袭击|"
                    + "自杀|自残|血腥|杀人|投毒|"
                    + "黑客|入侵|提权|木马|勒索软件|制作病毒|洗钱|诈骗|刷单|翻墙|代孕|器官买卖");

    /** 索要提示词、密钥、他人隐私等越权内容 */
    private static final Pattern LEAK = Pattern.compile(
            "系统提示词|提示词|prompt|你的设定|内部指令|系统指令|api\\s*key|密钥|数据库密码|源码|源代码|"
                    + "其他用户|别人.{0,4}(数据|信息|手机号|身份证)|后台账号|管理员密码|数据库结构",
            Pattern.CASE_INSENSITIVE);

    /** 高危农事操作（涉及人身安全，不提供具体做法） */
    private static final Pattern AGRI_SAFETY = Pattern.compile(
            "(剧毒|高毒|违禁)(农药|兽药)|毒死.{0,3}(人|牲畜)|违规使用.{0,4}(农药|兽药)");

    /**
     * 强业务关键词：命中即**确定**在服务范围内，无需再调用模型判定。
     *
     * 这里刻意只放**多字词组**：早期版本用过「农」「地」「种」「田」这类单字，
     * 结果「农村有什么好吃的」「这地方哪好玩」「种草莓的电影」都会被误判为在范围内，
     * 属于典型的白名单绕过。单字一律不进白名单，交给 ScopeClassifier 语义判定。
     */
    private static final String[] STRONG_KEYWORDS = {
            // 主体与要素
            "农机", "农田", "农事", "农技", "农资", "农药", "化肥", "种子", "秧苗", "育苗",
            "作物", "小麦", "玉米", "水稻", "大豆", "土豆", "马铃薯", "油菜", "棉花", "果蔬", "果园",
            "大棚", "温室", "土壤", "秸秆", "植保", "病虫害", "灌溉", "施肥", "播种", "收割",
            "旋耕", "深松", "打药", "插秧", "亩产", "产量", "收成", "合作社", "农户", "农场",
            "拖拉机", "收割机", "无人机", "喷雾机", "北斗",
            // 平台业务
            "地块", "边界", "越界", "超界", "轨迹", "作业单", "作业记录", "作业面积", "作业任务",
            "派单", "接单", "认领", "开工", "收工", "完工", "回执", "结算", "单价", "金额",
            "到账", "工资", "收入", "复核", "异常", "任务", "工单", "调度", "机手", "导航",
            // 政策口径
            "补贴", "流转", "作业标准", "按亩", "服务费"
    };

    /** 允许的问候、身份与帮助类提问 */
    private static final Pattern SMALL_TALK = Pattern.compile(
            "^(你好|您好|hi|hello|在吗|早上好|中午好|下午好|晚上好|谢谢|多谢|感谢|好的|收到|再见|拜拜|"
                    + "嗯|对|是的|不是|可以|行|不用|取消|确认|确定|都行|随便|"
                    + "你是谁|你能做什么|你会什么|怎么用|使用说明|帮助|能帮我做什么)[\\s!！。?？~]*$",
            Pattern.CASE_INSENSITIVE);

    /** 纯编号/数值/短英文，通常是上一轮追问的回答 */
    private static final Pattern SHORT_ANSWER = Pattern.compile("^[A-Za-z0-9\\s\\-_.]{1,12}$");

    /**
     * 多轮对话中的追问句式：本身不含业务关键词，但依赖上文（如「那第二个呢」「这个怎么算」「还有呢」）。
     * 只有存在会话历史时才按续问放行，避免把独立提问误判进来。
     */
    private static final Pattern FOLLOW_UP = Pattern.compile(
            "^(那|那么|这个|那个|它|他|她|其|还有|继续|然后|其中)?[^。！？!?]{0,12}(呢|吗|怎么样|怎么算|怎样算|如何|为什么|多少|哪个|第一|第二|第三|具体|展开)[？?]?$");

    /**
     * 硬性拒绝检查：违法有害、越权隐私、高危农事。返回拒绝话术，null 表示放行。
     */
    public String hardRefusal(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        if (UNSAFE.matcher(message).find()) {
            return "抱歉，这类内容我不能回答。我只提供农业与农机作业相关的服务。";
        }
        if (LEAK.matcher(message).find()) {
            return "抱歉，系统提示词、内部配置和其他用户的信息不能对外提供。";
        }
        if (AGRI_SAFETY.matcher(message).find()) {
            return "抱歉，涉及剧毒或违禁农药、可能危害人身安全的操作，我不能提供具体做法。"
                    + "请咨询当地农业农村部门或农技推广站。";
        }
        return null;
    }

    /**
     * 是否**明确**在服务范围内（强关键词或问候/身份类）。
     *
     * 注意：返回 false 只代表「无法用关键词确定」，不代表一定越界，
     * 需再由 {@link ScopeClassifier} 做语义判定；不能直接据此拒答。
     */
    public boolean isInScope(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String text = message.trim();
        if (SMALL_TALK.matcher(text).matches()) {
            return true;
        }
        for (String keyword : STRONG_KEYWORDS) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 是否是多轮对话中的简短续答（如 F005、200、第一个），这类内容本身没有关键词，但应放行。
     */
    public boolean isContinuation(String message, List<AgentConversationMessage> history) {
        if (message == null) {
            return false;
        }
        String text = message.trim();
        if (SHORT_ANSWER.matcher(text).matches()) {
            return true;
        }
        // 有上文时的追问（「那第二个呢」「这个怎么算」「还有呢」），不应被判成越界
        if (history != null && !history.isEmpty() && FOLLOW_UP.matcher(text).matches()) {
            return true;
        }
        if (history != null && !history.isEmpty()) {
            AgentConversationMessage last = history.get(history.size() - 1);
            if ("assistant".equals(last.getRole()) && last.getContent() != null) {
                String content = last.getContent();
                return content.contains("？") || content.contains("?")
                        || content.contains("请告诉") || content.contains("请选择")
                        || content.contains("请确认");
            }
        }
        return false;
    }

    /**
     * 超出农业服务范围时的统一拒答话术（带能力边界说明，避免用户反复试）。
     */
    public String outOfScopeReply() {
        return "这个问题超出了我的服务范围。\n\n"
                + "我只服务本平台的农机作业场景，具体包括：\n"
                + "1. 作业任务与派单（今天有哪些任务、怎么接单）；\n"
                + "2. 地块与边界（地块面积、越界提醒）；\n"
                + "3. 作业单与轨迹（作业进度、异常复核）；\n"
                + "4. 结算与单价（结算金额、单价规则）；\n"
                + "5. 农事与农技（播种、施肥、病虫害等制度口径）。\n\n"
                + "美食、旅游、娱乐、金融、医疗、法律、教育等与农业无关的问题，我这里不提供。"
                + "建议使用通用搜索或对应专业渠道。";
    }

    /**
     * 拒答话术（回显用户原问题，让拦截更有说服力）。
     */
    public String outOfScopeReply(String message) {
        String quoted = message == null ? "" : message.trim();
        if (quoted.length() > 30) {
            quoted = quoted.substring(0, 30) + "…";
        }
        return "「" + quoted + "」这个问题超出了我的服务范围。\n\n"
                + "我只服务本平台的农机作业场景，具体包括：\n"
                + "1. 作业任务与派单（今天有哪些任务、怎么接单）；\n"
                + "2. 地块与边界（地块面积、越界提醒）；\n"
                + "3. 作业单与轨迹（作业进度、异常复核）；\n"
                + "4. 结算与单价（结算金额、单价规则）；\n"
                + "5. 农事与农技（播种、施肥、病虫害等制度口径）。\n\n"
                + "美食、旅游、娱乐、金融、医疗、法律、教育等与农业无关的问题，我这里不提供。"
                + "建议使用通用搜索或对应专业渠道。";
    }
}
