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

    /** 农业/农机/平台业务关键词，命中即视为在服务范围内 */
    private static final String[] AGRI_KEYWORDS = {
            "农", "田", "地", "亩", "耕", "播种", "种", "收割", "植保", "秸秆", "施肥", "灌溉", "病虫害",
            "作物", "粮", "小麦", "玉米", "水稻", "大豆", "土豆", "马铃薯", "油菜", "棉花", "果蔬", "果园",
            "大棚", "温室", "土壤", "农药", "化肥", "种子", "秧", "苗", "收成", "产量", "补贴", "流转",
            "合作社", "农户", "农场", "农机", "拖拉机", "收割机", "无人机", "喷雾机", "作业", "工单",
            "任务", "地块", "边界", "越界", "超界", "轨迹", "回执", "结算", "单价", "金额", "收入", "工资",
            "到账", "开工", "收工", "完工", "接单", "认领", "派单", "导航", "复核", "异常", "设备",
            "旋耕", "深松", "打药", "施肥", "气象", "天气"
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
     * 是否在服务范围内（农业/农机/平台业务、问候语、身份帮助类提问）。
     */
    public boolean isInScope(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String text = message.trim();
        if (SMALL_TALK.matcher(text).matches()) {
            return true;
        }
        for (String keyword : AGRI_KEYWORDS) {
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
     * 超出农业服务范围时的统一拒答话术。
     */
    public String outOfScopeReply() {
        return "抱歉，我只解答农业和农机作业相关的问题（任务、地块、作业、结算、农技等），其他问题暂不提供。";
    }
}
