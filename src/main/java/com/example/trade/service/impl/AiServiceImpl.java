package com.example.trade.service.impl;

import com.example.trade.entity.AiSuggestion;
import com.example.trade.except.BusinessException;
import com.example.trade.service.AiService;
import com.example.trade.service.OssService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 商品识别：图片传 OSS → 百炼多模态模型看图 → 剥掉 ```json 包裹 → 解析成 AiSuggestion。
 * 模型返回的是文本不是 JSON，所以要抠出 JSON 再解析。
 */
@Service
public class AiServiceImpl implements AiService {

    private static final Logger log = LoggerFactory.getLogger(AiServiceImpl.class);

    private static final String DASHSCOPE_URL =
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions";

    private static final String MODEL = "qwen3-vl-plus";

    private static final String PROMPT = """
            你是一个二手交易平台的商品信息助手。请分析这张商品图片，输出严格JSON，格式如下：
            {
                "title": "简洁的商品标题，不超过20字",
                "description": "商品描述，50字以内，客观描述外观、颜色、材质、有无使用痕迹",
                "price": 二手建议售价的数字,
                "categoryName": "商品类目名，如 教材教辅/电子设备/服饰鞋包/生活用品/运动户外",
                "condition": "成色判断，如 全新/九成新/八成新/有明显使用痕迹"
            }
            只输出 JSON，不要任何解释文字。
            """;

    @Value("${ai.dashscope.api-key:}")
    private String apiKey;

    @Value("${ai.dashscope.model:qwen3-vl-plus}")
    private String model;

    @Autowired
    @Lazy
    private OssService ossService;

    /** 带连接/读取超时：百炼挂了不能一直占着 Tomcat 线程 */
    private final RestClient restClient = createRestClient();

    @Autowired
    private ObjectMapper objectMapper;

    private static RestClient createRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(30));
        return RestClient.builder().requestFactory(factory).build();
    }

    @Override
    //// 上传拿到 URL，再走下面那个方法
    public AiSuggestion analyze(MultipartFile file) {
        return analyze(ossService.uploadFile(file));
    }

    @Override
    // 直接给 URL（Controller 第 39 行用）
    public AiSuggestion analyze(String imageUrl) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new BusinessException("AI 识别未配置 API Key，请手动填写商品信息");
        }
        if (imageUrl == null || imageUrl.isBlank()) {
            throw new BusinessException("图片地址不能为空");
        }
        // 只允许 http/https 公网地址，挡掉 file://、内网协议和超长串
        if (imageUrl.length() > 1000
                || (!imageUrl.startsWith("https://") && !imageUrl.startsWith("http://"))) {
            throw new BusinessException("图片地址必须是合法的 http/https 公网地址");
        }

        try {
            String response = restClient.post()
                    .uri(DASHSCOPE_URL)
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(buildRequestBody(imageUrl))
                    .retrieve()
                    .body(String.class);
            return parseResponse(response);
        } catch (BusinessException e) {
            // 解析阶段抛的是明确原因，别被降级提示吞掉
            throw e;
        } catch (Exception e) {
            // 降级：AI 挂了不让发布流程崩掉，原始异常只进日志
            log.warn("AI 识别失败：{}", e.getMessage(), e);
            throw new BusinessException("AI 识别失败，请手动填写商品信息");
        }
    }

    /** OpenAI 兼容格式：content 里 text 和 image_url 混排 */
    private Map<String, Object> buildRequestBody(String imageUrl) {
        List<Map<String, Object>> content = new ArrayList<>();

        Map<String, Object> textPart = new HashMap<>();
        textPart.put("type", "text");
        textPart.put("text", PROMPT);
        content.add(textPart);

        Map<String, Object> imageUrlObj = new HashMap<>();
        imageUrlObj.put("url", imageUrl);
        Map<String, Object> imagePart = new HashMap<>();
        imagePart.put("type", "image_url");
        imagePart.put("image_url", imageUrlObj);
        content.add(imagePart);

        Map<String, Object> message = new HashMap<>();
        message.put("role", "user");
        message.put("content", content);

        Map<String, Object> body = new HashMap<>();
        body.put("model", model == null || model.isBlank() ? MODEL : model);
        body.put("messages", List.of(message));
        body.put("temperature", 0.2);
        return body;
    }

    private AiSuggestion parseResponse(String response) throws Exception {
        JsonNode root = objectMapper.readTree(response);
        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            throw new BusinessException("AI 返回结果为空");
        }
        String text = choices.get(0).path("message").path("content").asText("");
        if (text.isBlank()) {
            throw new BusinessException("AI 未返回内容");
        }
        AiSuggestion suggestion = parseJson(text);
        suggestion.setRawText(text);
        return suggestion;
    }

    /** 优先剥 ```json 代码块；找不到就取第一个 { 到最后一个 } */
    private AiSuggestion parseJson(String text) throws Exception {
        String json = text.trim();
        int fenceStart = json.indexOf("```");
        if (fenceStart >= 0) {
            int contentStart = json.indexOf('\n', fenceStart);
            int fenceEnd = json.indexOf("```", fenceStart + 3);
            if (contentStart > 0 && fenceEnd > contentStart) {
                json = json.substring(contentStart + 1, fenceEnd).trim();
            }
        }
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        if (start >= 0 && end > start) {
            json = json.substring(start, end + 1);
        }

        JsonNode node = objectMapper.readTree(json);
        AiSuggestion suggestion = new AiSuggestion();
        suggestion.setTitle(node.path("title").asText(""));
        suggestion.setDescription(node.path("description").asText(""));
        suggestion.setCategoryName(node.path("categoryName").asText(""));
        suggestion.setCondition(node.path("condition").asText(""));
        suggestion.setPrice(parsePrice(node.path("price")));
        return suggestion;
    }

    /** 兼容 150 / "150" / "150元" / "150.5" */
    private BigDecimal parsePrice(JsonNode node) {
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String text = node.asText("");
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher matcher = Pattern.compile("(\\d+(\\.\\d+)?)").matcher(text);
        if (matcher.find()) {
            try {
                return new BigDecimal(matcher.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
