package com.agri.cms.framework.web.service;

import com.agri.cms.common.constant.CacheConstants;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.redis.RedisCache;
import com.agri.cms.common.exception.user.CaptchaException;
import com.agri.cms.common.exception.user.CaptchaExpireException;
import com.agri.cms.common.utils.StringUtils;
import com.agri.cms.common.utils.sign.Base64;
import com.agri.cms.common.utils.uuid.IdUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

/**
 * 图形验证码（字符图片）服务
 *
 * <p>使用 Graphics2D 自绘 4 位字符验证码：每个字符随机颜色、字体与旋转角度，
 * 搭配浅色渐变背景、彩色半透明干扰线与噪点。验证码文本按 uuid 存入 Redis，
 * 登录时凭 uuid 与用户输入比对，校验通过后立即删除，防止重复使用。</p>
 *
 * @author doubao
 */
@Component
public class ImageCaptchaService {

    /** 去掉易混淆的 0/O、1/I/L */
    private static final char[] CHARS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();

    private static final Font[] FONTS = {
            new Font("Arial", Font.BOLD, 25),
            new Font("Verdana", Font.BOLD, 24),
            new Font("Georgia", Font.BOLD, 25),
            new Font("Courier New", Font.BOLD, 25)
    };

    /** 一组鲜艳协调、在浅底上清晰的颜色 */
    private static final Color[] COLORS = {
            new Color(0x2563EB), new Color(0xDB2777), new Color(0x16A34A),
            new Color(0xEA580C), new Color(0x7C3AED), new Color(0x0891B2),
            new Color(0xDC2626), new Color(0x4F46E5)
    };

    private static final int WIDTH = 140;
    private static final int HEIGHT = 44;

    private final SecureRandom random = new SecureRandom();

    @Resource
    private RedisCache redisCache;

    /**
     * 生成图形验证码，返回 uuid 与 base64 图片（字段 img）。
     */
    public AjaxResult create() throws Exception {
        char[] text = randomText(4);
        BufferedImage image = draw(text);

        // 验证码文本存入 Redis，key 与短信验证码同前缀但用 uuid 区分，不会与手机号冲突
        String uuid = IdUtils.simpleUUID();
        redisCache.setCacheObject(CacheConstants.CAPTCHA_CODE_KEY + uuid, new String(text),
                Constants.CAPTCHA_EXPIRATION, TimeUnit.MINUTES);

        // 图片转 base64
        String base64;
        try (ByteArrayOutputStream os = new ByteArrayOutputStream()) {
            ImageIO.write(image, "jpg", os);
            base64 = Base64.encode(os.toByteArray());
        }

        AjaxResult ajax = AjaxResult.success();
        ajax.put(Constants.UUID, uuid);
        ajax.put("img", base64);
        return ajax;
    }

    private char[] randomText(int len) {
        char[] buf = new char[len];
        for (int i = 0; i < len; i++) {
            buf[i] = CHARS[random.nextInt(CHARS.length)];
        }
        return buf;
    }

    private BufferedImage draw(char[] text) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // 浅色渐变背景
        g.setPaint(new GradientPaint(0, 0, new Color(0xF8FAFC), WIDTH, HEIGHT, new Color(0xEEF2FF)));
        g.fillRect(0, 0, WIDTH, HEIGHT);

        // 彩色半透明干扰线
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.4f));
        g.setStroke(new BasicStroke(1.2f));
        for (int i = 0; i < 4; i++) {
            g.setColor(COLORS[random.nextInt(COLORS.length)]);
            g.drawLine(random.nextInt(WIDTH), random.nextInt(HEIGHT),
                    random.nextInt(WIDTH), random.nextInt(HEIGHT));
        }

        // 彩色噪点
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.6f));
        for (int i = 0; i < 26; i++) {
            g.setColor(COLORS[random.nextInt(COLORS.length)]);
            g.fillRect(random.nextInt(WIDTH), random.nextInt(HEIGHT), 2, 2);
        }

        // 每个字符：随机颜色、字体、旋转角度与轻微位移
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
        int slot = 30;
        int startX = 14;
        for (int i = 0; i < text.length; i++) {
            AffineTransform saved = g.getTransform();
            Font font = FONTS[random.nextInt(FONTS.length)];
            g.setFont(font);
            FontMetrics fm = g.getFontMetrics(font);

            int x = startX + i * slot + random.nextInt(5) - 2;
            // 垂直居中的基线位置，加少量随机
            int baseline = (HEIGHT + fm.getAscent() - fm.getDescent()) / 2 + random.nextInt(3) - 1;

            g.translate(x, baseline);
            g.rotate(Math.toRadians(random.nextInt(40) - 20));
            g.setColor(COLORS[random.nextInt(COLORS.length)]);
            g.drawString(String.valueOf(text[i]), 0, 0);
            g.setTransform(saved);
        }

        // 很淡的边框，让卡片更精致
        g.setColor(new Color(0xE2E8F0));
        g.drawRect(0, 0, WIDTH - 1, HEIGHT - 1);

        g.dispose();
        return image;
    }

    /**
     * 校验图形验证码。
     *
     * @param uuid 验证码唯一标识
     * @param code 用户输入的验证码
     */
    public void validate(String uuid, String code) {
        if (StringUtils.isEmpty(uuid)) {
            throw new CaptchaExpireException();
        }
        String key = CacheConstants.CAPTCHA_CODE_KEY + uuid;
        String cached = redisCache.getCacheObject(key);
        if (cached == null) {
            throw new CaptchaExpireException();
        }
        if (StringUtils.isEmpty(code) || !code.equalsIgnoreCase(cached)) {
            throw new CaptchaException();
        }
        // 校验通过后立即删除，验证码只能使用一次
        redisCache.deleteObject(key);
    }
}
