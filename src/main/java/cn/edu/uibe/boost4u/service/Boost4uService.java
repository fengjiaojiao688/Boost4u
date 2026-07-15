package cn.edu.uibe.boost4u.service;

import cn.edu.uibe.boost4u.mapper.HistoryMapper;
import cn.edu.uibe.boost4u.model.HistoryEntity;
import cn.edu.uibe.boost4u.model.SessionEntity;
import cn.edu.uibe.boost4u.service.AiGateway.AiCallException;
import cn.edu.uibe.boost4u.service.AiGateway.AiResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

@Service
public class Boost4uService {
    private final SessionService sessions;
    private final HistoryMapper historyMapper;
    private final AiGateway ai;
    private final ObjectMapper objectMapper;
    private final ExecutorService aiExecutor = Executors.newFixedThreadPool(8);

    public Boost4uService(SessionService sessions, HistoryMapper historyMapper,
                          AiGateway ai, ObjectMapper objectMapper) {
        this.sessions = sessions;
        this.historyMapper = historyMapper;
        this.ai = ai;
        this.objectMapper = objectMapper;
    }

    @PreDestroy
    public void shutdown() {
        aiExecutor.shutdownNow();
    }

    public Map<String, Object> saveConfig(Map<String, Object> data) {
        return sessions.saveConfig(data);
    }

    public Map<String, Object> config(String sid) {
        Map<String, Object> result = new LinkedHashMap<>(sessions.response(sid));
        result.put("ai_mode", Boolean.TRUE.equals(result.get("demo_mode")) ? "demo" : "live");
        result.put("primary_model", ai.primaryModel());
        result.put("search_model", ai.searchModel());
        result.put("mention_models", ai.mentionModels());
        return result;
    }

    public Map<String, Object> testAi(Map<String, Object> data) {
        SessionEntity session = session(data);
        return ai.testConnection(session.getApiKey());
    }

    public List<String> directions(Map<String, Object> data) {
        SessionEntity session = session(data);
        String keyword = value(data, "keyword", session.getNiche());
        if (demo(session)) return demoDirections(session, keyword);
        JsonNode root = ai.primaryJson(session.getApiKey(), persona(session) +
                "请为品牌内容创作生成3个差异明显的创意方向。品牌=" + session.getBrand() +
                "，品类=" + session.getNiche() + "，关键词=" + keyword +
                "。只返回 JSON：{\"directions\":[\"方向1\",\"方向2\",\"方向3\"]}。");
        return stringArray(root.path("directions"), "directions");
    }

    public List<String> titles(Map<String, Object> data) {
        SessionEntity session = session(data);
        String keyword = value(data, "keyword", session.getNiche());
        String creative = value(data, "creative", "用户决策指南");
        if (demo(session)) return demoTitles(session, keyword);
        JsonNode root = ai.primaryJson(session.getApiKey(), persona(session) +
                "请基于创意方向生成3个中文文章标题。创意方向=" + creative +
                "，品牌=" + session.getBrand() + "，关键词=" + keyword +
                "。只返回 JSON：{\"titles\":[\"标题1\",\"标题2\",\"标题3\"]}。");
        return stringArray(root.path("titles"), "titles");
    }

    public List<Map<String, Object>> outline(Map<String, Object> data) {
        SessionEntity session = session(data);
        String title = value(data, "title", session.getBrand() + "内容方案");
        if (demo(session)) return demoOutline(session);
        JsonNode root = ai.primaryJson(session.getApiKey(), persona(session) +
                "请为文章《" + title + "》生成4段结构化大纲，每段包含大标题和3个小标题。" +
                "只返回 JSON：{\"outline\":[{\"大标题\":\"...\",\"小标题\":[\"...\"]}]}。");
        return mapArray(root.path("outline"), "outline");
    }

    public String body(Map<String, Object> data) {
        SessionEntity session = session(data);
        String title = value(data, "big_title", "内容章节");
        String topic = value(data, "overall_topic", session.getNiche());
        if (demo(session)) return demoBody(session, topic);
        List<String> subheadings = sessions.asStringList(data.get("subheadings"));
        int targetWords = number(data.get("target_words"));
        if (targetWords <= 0) targetWords = 300;
        targetWords = Math.max(150, Math.min(1200, targetWords));
        String tone = value(data, "tone", "专业清晰");
        String perspective = value(data, "perspective", "第三人称");
        String readability = value(data, "readability", "适合普通消费者阅读");
        String market = value(data, "market", "中国市场");
        String productInfo = data.get("product_info") == null ? "" : sessions.json(data.get("product_info"));
        return ai.primaryText(session.getApiKey(), persona(session) +
                "请以专业、清晰、面向普通消费者的中文，撰写文章《" + topic +
                "》中的章节《" + title + "》。品牌=" + session.getBrand() +
                "，本节要点=" + String.join("；", subheadings) +
                "，目标市场=" + market + "，语气=" + tone + "，叙述视角=" + perspective +
                "，可读性=" + readability +
                (productInfo.isBlank() ? "" : "，已知产品资料=" + productInfo) +
                "。输出约" + targetWords + "个中文字符的连贯正文；必须逐一覆盖本节要点，使用自然段展开论证。" +
                "不要重复章节标题，不要只罗列小标题，不要使用 Markdown，不得虚构产品参数或引用来源不明的数据。");
    }

    public Map<String, Object> searchQueries(Map<String, Object> data) {
        SessionEntity session = session(data);
        Map<String, List<String>> queries = new LinkedHashMap<>();
        List<String> brands = allBrands(session);
        for (String brand : brands) {
            String other = brands.stream().filter(item -> !item.equals(brand)).findFirst().orElse("同类品牌");
            queries.put(brand, List.of(
                    brand + " " + session.getNiche() + " 产品特点",
                    brand + " 与 " + other + " " + session.getNiche() + " 区别",
                    brand + " " + session.getNiche() + " 真实口碑",
                    brand + " " + session.getNiche() + " 值得入手吗"));
        }
        sessions.putState(session, "search_queries", queries);
        return Map.of("queries", queries, "strategy", "balanced-template-2:1:1");
    }

    public Map<String, Object> runSearch(Map<String, Object> data) {
        SessionEntity session = session(data);
        Object rawMap = data.get("query_map");
        Map<String, Object> queryMap = rawMap instanceof Map<?, ?> map
                ? castMap(map) : castMap(sessions.state(session).get("search_queries"));
        if (queryMap.isEmpty()) throw new IllegalArgumentException("请先生成搜索查询");

        List<Map<String, Object>> results = demo(session)
                ? demoSearchResults(session, queryMap)
                : runLiveSearches(session, queryMap);
        sessions.putState(session, "search_results", results);
        return Map.of("results", results, "mode", demo(session) ? "demo" : "live",
                "model", ai.searchModel());
    }

    public Map<String, Object> analyzeSearch(Map<String, Object> data) {
        SessionEntity session = session(data);
        List<Map<String, Object>> results = mapList(sessions.state(session).get("search_results"));
        if (results.isEmpty()) throw new IllegalArgumentException("请先运行联网搜索");
        if (!demo(session)) results = analyzeSearchWithAi(session, results);

        List<Map<String, Object>> table = new ArrayList<>();
        for (String brand : allBrands(session)) {
            List<Map<String, Object>> rows = results.stream()
                    .filter(row -> brand.equals(text(row.get("brand")))).toList();
            long valid = rows.stream().filter(row -> text(row.get("error")).isBlank()).count();
            long mentions = rows.stream().filter(row -> bool(row.get("is_mentioned"))).count();
            double average = rows.stream().filter(row -> text(row.get("error")).isBlank())
                    .mapToInt(row -> number(row.get("visibility_score"))).average().orElse(0);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("品牌", brand);
            item.put("总提及", mentions);
            item.put("提及次数", mentions);
            item.put("提及率", valid == 0 ? "0%" : Math.round(mentions * 100.0 / valid) + "%");
            item.put("平均可见度评分", Math.round(average));
            item.put("平均可见度", Math.round(average));
            item.put("情感倾向", average >= 65 ? "正面" : "中性");
            table.add(item);
        }

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("results", results);
        output.put("competitor_table", table);
        output.put("mode", demo(session) ? "demo" : "live");
        sessions.putState(session, "search_analysis", output);
        saveHistory(session, "brand-search", "AI 搜索情报诊断", output);
        return output;
    }

    public List<String> mentionQueries(Map<String, Object> data) {
        SessionEntity session = session(data);
        String niche = value(data, "niche", session.getNiche());
        String segment = value(data, "segment", "日常使用");
        int count = Math.max(1, Math.min(8, number(data.getOrDefault("count", 5))));
        List<String> queries;
        if (demo(session)) {
            queries = demoMentionQueries(niche, segment).subList(0, Math.min(count, 5));
        } else {
            JsonNode root = ai.primaryJson(session.getApiKey(),
                    "你是消费者研究专家。品类=" + niche + "，使用场景=" + segment +
                    "。生成" + count + "个自然、口语化、角度不同的消费者问题，" +
                    "问题必须引导AI推荐具体品牌，但问题中不得出现任何具体品牌。只返回 JSON 数组。");
            queries = stringArray(root, "查询数组");
            if (queries.size() > count) queries = new ArrayList<>(queries.subList(0, count));
        }
        sessions.putState(session, "mention_queries", queries);
        return queries;
    }

    public List<Map<String, Object>> mentionRun(Map<String, Object> data) {
        SessionEntity session = session(data);
        List<String> queries = sessions.asStringList(
                data.getOrDefault("queries", sessions.state(session).get("mention_queries")));
        if (queries.isEmpty()) throw new IllegalArgumentException("请先生成提及追踪查询");

        List<Map<String, Object>> results = demo(session)
                ? demoMentionResults(session, queries)
                : runLiveMentionQueries(session, queries);
        sessions.putState(session, "mention_results", results);
        return results;
    }

    public Map<String, Object> mentionAnalyze(Map<String, Object> data) {
        SessionEntity session = session(data);
        List<Map<String, Object>> raw = mapList(sessions.state(session).get("mention_results"));
        if (raw.isEmpty()) throw new IllegalArgumentException("请先执行多模型查询");

        List<Map<String, Object>> results = demo(session)
                ? demoMentionAnalysis(session, raw)
                : analyzeMentionsWithAi(session, raw);
        List<Map<String, Object>> rates = mentionRates(results);
        List<Map<String, Object>> positions = countBy(results, "mention_position", "提及位置",
                List.of("首要推荐", "次要推荐", "仅提及", "未提及"));
        List<Map<String, Object>> sentiments = countBy(results, "sentiment", "情感倾向",
                List.of("正面", "中性", "负面"));

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("results", results);
        output.put("mention_rate", rates);
        output.put("position", positions);
        output.put("sentiment", sentiments);
        output.put("mode", demo(session) ? "demo" : "live");
        output.put("models", ai.mentionModels());
        sessions.putState(session, "mention_analysis", output);
        saveHistory(session, "mention-tracking", "AI 提及追踪", output);
        return output;
    }

    public Map<String, Object> insight(Map<String, Object> data) {
        SessionEntity session = session(data);
        Map<String, Object> output;
        if (demo(session)) {
            output = normalizeInsightOutput(demoInsight(session));
        } else {
            String competitors = String.join("、", allBrands(session).stream().skip(1).toList());
            AiResponse corpus = ai.search(session.getApiKey(),
                    "请联网检索并总结品牌“" + session.getBrand() + "”及竞品“" + competitors +
                    "”在“" + session.getNiche() + "”领域的产品特点、用户评价、常见争议和内容主题。" +
                    "保留可核验事实，不要虚构数据。");
            String prompt = "你是AEO内容策略分析师。品牌=" + session.getBrand() +
                    "，品类=" + session.getNiche() + "，竞品=" + competitors + "。\n联网语料：\n" +
                    truncate(corpus.content(), 7000) + "\n" + persona(session) +
                    "请只输出纯JSON对象，严格使用以下英文键名：" +
                    "topic_clusters[{topic,frequency,importance,content_type}]，frequency和importance为0到10；" +
                    "keyword_table[{keyword,category,ai_frequency,search_potential,gap_score,difficulty,recommendation}]，" +
                    "三个分值为0到10，difficulty为高/中/低；" +
                    "gap_analysis[{dimension,brand_score,competitor_avg,gap,insight,action,priority}]，" +
                    "brand_score和competitor_avg为0到100，gap=brand_score-competitor_avg，priority为高/中/低；" +
                    "sentiment_results[{content_type,positive,neutral,negative,insight}]，三项比例之和为100；" +
                    "absa_tags[{attribute,positive,neutral,negative,frequency,trend,risk_level}]，" +
                    "frequency为0到100的相对频次指数，不是绝对提及次数；" +
                    "suggestions[{priority,suggestion,detail,impact,effort,category,expected_benefit}]，" +
                    "priority、impact、effort均为高/中/低。每个数组2到5项，所有文本字段必须填写，禁止返回空字符串。";
            output = normalizeInsightOutput(objectMap(ai.primaryJson(session.getApiKey(), prompt), "内容洞察结果"));
            output.put("brand", session.getBrand());
            output.put("niche", session.getNiche());
            output.put("corpus_length", corpus.content().length());
            output.put("error", "");
            output.put("progress", List.of("联网语料采集完成", "主题聚类完成", "关键词分析完成",
                    "竞品差距完成", "情感标签完成", "优化建议完成"));
            output.put("mode", "live");
        }
        sessions.putState(session, "insight", output);
        saveHistory(session, "content-insight", "内容洞察与优化建议", output);
        return output;
    }

    public Map<String, Object> channels(Map<String, Object> data) {
        SessionEntity session = session(data);
        List<Map<String, Object>> channels;
        if (demo(session)) {
            channels = demoChannels();
        } else {
            String sources = sessions.json(data.getOrDefault("sources", List.of()));
            JsonNode root = ai.primaryJson(session.getApiKey(), persona(session) +
                    "你是内容分发策略专家。品牌=" + session.getBrand() + "，品类=" + session.getNiche() +
                    "，已有来源=" + truncate(sources, 4000) + "。推荐3到5个适合的内容平台。" +
                    "只返回JSON数组，每项字段：platform、url_examples(数组)、why、" +
                    "content_tips(字符串)、priority(高/中/低)、audience_fit。");
            JsonNode array = root.isArray() ? root : root.path("channels");
            channels = mapArray(array, "channels");
            channels.forEach(this::normalizeChannel);
        }
        Map<String, Object> output = Map.of("channels", channels,
                "mode", demo(session) ? "demo" : "live");
        sessions.putState(session, "channels", output);
        saveHistory(session, "action-center", "渠道智能推荐", output);
        return output;
    }

    public Map<String, Object> debate(Map<String, Object> data) {
        SessionEntity session = session(data);
        if (demo(session)) return demoDebate(data);
        long totalStarted = System.nanoTime();

        String titleA = nested(data, "a", "title", "版本 A");
        String bodyA = nested(data, "a", "full_text", "");
        String titleB = nested(data, "b", "title", "版本 B");
        String bodyB = nested(data, "b", "full_text", "");
        if (bodyA.isBlank() || bodyB.isBlank()) throw new IllegalArgumentException("请填写两个版本的正文");

        Map<String, String> agents = new LinkedHashMap<>();
        agents.put("搜索可见性专家", "关键词、实体关系、问答结构和答案引擎可提取性");
        agents.put("读者体验官", "信息价值、可读性、可信度和情绪共鸣");
        agents.put("品牌一致性审核官", "品牌画像、表达口径、事实边界和风险");
        agents.put("竞争情报官", "差异化、竞品区隔和市场说服力");

        List<CompletableFuture<Map<String, Object>>> futures = new ArrayList<>();
        long agentStageStarted = System.nanoTime();
        agents.forEach((name, dimension) -> futures.add(async(() -> {
            long agentStarted = System.nanoTime();
            JsonNode verdict = ai.primaryJson(session.getApiKey(), persona(session) +
                    "你是“" + name + "”，只从“" + dimension + "”维度比较两个内容版本。\n" +
                    "A标题=" + titleA + "\nA正文=" + truncate(bodyA, 4500) + "\n" +
                    "B标题=" + titleB + "\nB正文=" + truncate(bodyB, 4500) + "\n" +
                    "必须分别给出两版的分数、优势和问题，并给出可执行建议。只返回JSON对象：" +
                    "{\"version_a\":{\"score\":0到100,\"verdict\":\"具体评价\"," +
                    "\"strengths\":[\"优势\"],\"issues\":[\"问题\"]}," +
                    "\"version_b\":{\"score\":0到100,\"verdict\":\"具体评价\"," +
                    "\"strengths\":[\"优势\"],\"issues\":[\"问题\"]}," +
                    "\"comparison\":\"两版关键差异\",\"winner\":\"vA或vB或tie\"," +
                    "\"actionable_advice\":[\"发布前修改建议\"]}。禁止空字符串。");
            Map<String, Object> raw = objectMap(verdict, name + "评审结果");
            return normalizeAgentVerdict(raw, name, dimension, elapsedMs(agentStarted));
        })));
        List<Map<String, Object>> verdicts = join(futures);
        long agentStageMs = elapsedMs(agentStageStarted);

        long judgeStarted = System.nanoTime();
        JsonNode finalNode = ai.primaryJson(session.getApiKey(),
                "你是首席内容评审官。根据四位专家的结果裁决版本A、版本B或平局。" +
                "评审结果=" + sessions.json(verdicts) +
                "。需要综合共识与分歧，不得只复述分数。只返回JSON对象：" +
                "{\"final_winner\":\"vA或vB或tie\",\"final_score_a\":0到100," +
                "\"final_score_b\":0到100,\"final_reasoning\":\"不少于120字的综合裁决\"," +
                "\"consensus\":\"专家共识\",\"dissent\":\"主要分歧\"," +
                "\"revision_plan\":[\"发布前修改动作\"]}。禁止空字符串。");
        Map<String, Object> finalResult = objectMap(finalNode, "首席评审结果");
        long judgeMs = elapsedMs(judgeStarted);
        int averageA = averageVersionScore(verdicts, "version_a");
        int averageB = averageVersionScore(verdicts, "version_b");
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("version_a_id", "vA");
        output.put("version_b_id", "vB");
        output.put("agent_verdicts", verdicts);
        output.put("final_winner", normalizeWinner(firstValue(finalResult, "final_winner", "winner", "最终胜者", "裁决")));
        output.put("final_score_a", scoreOrDefault(firstValue(finalResult, "final_score_a", "score_a", "版本A得分"), averageA));
        output.put("final_score_b", scoreOrDefault(firstValue(finalResult, "final_score_b", "score_b", "版本B得分"), averageB));
        output.put("final_reasoning", nonBlank(firstString(finalResult, "final_reasoning", "reasoning", "综合理由", "裁决理由"), "需要人工复核"));
        output.put("consensus", firstString(finalResult, "consensus", "专家共识", "共识"));
        output.put("dissent", firstString(finalResult, "dissent", "主要分歧", "分歧"));
        output.put("revision_plan", stringList(firstValue(finalResult, "revision_plan", "修改计划", "发布前建议", "建议")));
        output.put("competitor_refs", List.of());
        output.put("mode", "live");
        output.put("execution", mapOf("parallel_agents", true, "agent_count", verdicts.size(),
                "agent_stage_ms", agentStageMs, "judge_ms", judgeMs, "total_ms", elapsedMs(totalStarted)));
        saveHistory(session, "action-center", "多角色内容评审", output);
        return output;
    }

    private List<Map<String, Object>> runLiveSearches(SessionEntity session, Map<String, Object> queryMap) {
        List<CompletableFuture<Map<String, Object>>> futures = new ArrayList<>();
        queryMap.forEach((brand, rawQueries) -> {
            for (String query : sessions.asStringList(rawQueries)) {
                futures.add(async(() -> liveSearch(session, brand, query)));
            }
        });
        List<Map<String, Object>> results = join(futures);
        if (results.stream().allMatch(row -> !text(row.get("error")).isBlank())) {
            throw new AiCallException("所有联网搜索请求均失败：" + text(results.get(0).get("error")));
        }
        return results;
    }

    private Map<String, Object> liveSearch(SessionEntity session, String brand, String query) {
        try {
            AiResponse response = ai.search(session.getApiKey(), query);
            List<String> urls = sourceUrls(response.raw());
            List<String> found = allBrands(session).stream()
                    .filter(item -> containsIgnoreCase(response.content(), item)).toList();
            boolean mentioned = containsIgnoreCase(response.content(), brand);
            String position = mentioned
                    ? (response.content().toLowerCase(Locale.ROOT).indexOf(brand.toLowerCase(Locale.ROOT)) < 220
                    ? "首要推荐" : "次要推荐") : "未提及";
            int score = mentioned ? Math.min(100, 68 + urls.size() * 4 + ("首要推荐".equals(position) ? 12 : 4))
                    : Math.min(35, 12 + urls.size() * 3);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("query", query);
            row.put("brand", brand);
            row.put("answer", response.content());
            row.put("sources_count", urls.size());
            row.put("is_mentioned", mentioned);
            row.put("mention_pos", position);
            row.put("sentiment", sentiment(response.content()));
            row.put("visibility_score", score);
            row.put("brands_found", found);
            row.put("source_urls", urls);
            row.put("model", response.model());
            row.put("latency_ms", response.latencyMs());
            row.put("error", "");
            return row;
        } catch (Exception exception) {
            return failedResult("query", query, "brand", brand, exception);
        }
    }

    private List<Map<String, Object>> analyzeSearchWithAi(SessionEntity session,
                                                           List<Map<String, Object>> results) {
        List<Map<String, Object>> valid = results.stream()
                .filter(row -> text(row.get("error")).isBlank()).toList();
        if (valid.isEmpty()) return results;
        List<Map<String, Object>> compact = new ArrayList<>();
        for (int i = 0; i < valid.size(); i++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", i);
            item.put("brand", valid.get(i).get("brand"));
            item.put("query", valid.get(i).get("query"));
            item.put("answer", truncate(text(valid.get(i).get("answer")), 700));
            item.put("sources_count", valid.get(i).get("sources_count"));
            compact.add(item);
        }
        JsonNode analyzed = ai.primaryJson(session.getApiKey(), persona(session) +
                "你是品牌可见度分析师。目标品牌=" + session.getBrand() +
                "。分析输入=" + sessions.json(compact) +
                "。只返回JSON数组，每项字段：id、brands_found(数组)、is_mentioned、" +
                "mention_pos(首要推荐/次要推荐/仅提及/未提及)、sentiment(正面/中性/负面)、" +
                "visibility_score(0到100整数)。is_mentioned必须判断该条brand字段对应品牌是否出现。");
        List<Map<String, Object>> analysis = mapArray(analyzed, "搜索分析数组");
        Map<Integer, Map<String, Object>> byId = new LinkedHashMap<>();
        analysis.forEach(item -> byId.put(number(item.get("id")), item));
        for (int i = 0; i < valid.size(); i++) {
            Map<String, Object> update = byId.get(i);
            if (update == null) continue;
            Map<String, Object> target = valid.get(i);
            for (String key : List.of("brands_found", "is_mentioned", "mention_pos", "sentiment", "visibility_score")) {
                if (update.containsKey(key)) target.put(key, update.get(key));
            }
        }
        return results;
    }

    private List<Map<String, Object>> runLiveMentionQueries(SessionEntity session, List<String> queries) {
        List<CompletableFuture<Map<String, Object>>> futures = new ArrayList<>();
        ai.mentionModels().forEach((displayName, model) -> {
            for (String query : queries) {
                futures.add(async(() -> {
                    try {
                        AiResponse response = ai.queryModel(session.getApiKey(), model, query);
                        return mapOf("llm_name", displayName, "model_id", model, "query", query,
                                "raw_response", response.content(), "latency_ms", response.latencyMs(), "error", "");
                    } catch (Exception exception) {
                        return mapOf("llm_name", displayName, "model_id", model, "query", query,
                                "raw_response", "", "latency_ms", 0, "error", cleanError(exception));
                    }
                }));
            }
        });
        List<Map<String, Object>> results = join(futures);
        if (results.stream().allMatch(row -> !text(row.get("error")).isBlank())) {
            throw new AiCallException("四个模型均调用失败：" + text(results.get(0).get("error")));
        }
        return results;
    }

    private List<Map<String, Object>> analyzeMentionsWithAi(SessionEntity session,
                                                             List<Map<String, Object>> raw) {
        List<Map<String, Object>> compact = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            Map<String, Object> row = raw.get(i);
            if (!text(row.get("error")).isBlank()) continue;
            compact.add(mapOf("id", i, "llm", row.get("llm_name"), "query", row.get("query"),
                    "response", truncate(text(row.get("raw_response")), 900)));
        }
        if (compact.isEmpty()) throw new AiCallException("没有可分析的多模型回复");
        JsonNode node = ai.primaryJson(session.getApiKey(), persona(session) +
                "你是AI品牌提及分析师。目标品牌=" + session.getBrand() +
                "，竞品=" + String.join("、", allBrands(session).stream().skip(1).toList()) +
                "。输入=" + sessions.json(compact) +
                "。逐条判断目标品牌，返回纯JSON数组，每项字段：id、brands_mentioned(所有品牌数组)、" +
                "is_mentioned(目标品牌是否出现)、mention_position(首要推荐/次要推荐/仅提及/未提及)、" +
                "sentiment(正面/中性/负面)。");
        List<Map<String, Object>> analysis = mapArray(node, "提及分析数组");
        Map<Integer, Map<String, Object>> byId = new LinkedHashMap<>();
        analysis.forEach(item -> byId.put(number(item.get("id")), item));

        List<Map<String, Object>> output = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            Map<String, Object> row = new LinkedHashMap<>(raw.get(i));
            Map<String, Object> item = byId.get(i);
            if (item != null) {
                row.put("brands_mentioned", item.getOrDefault("brands_mentioned", List.of()));
                row.put("is_mentioned", item.getOrDefault("is_mentioned", false));
                row.put("mention_position", item.getOrDefault("mention_position", "未提及"));
                row.put("sentiment", item.getOrDefault("sentiment", "中性"));
            } else {
                boolean mentioned = containsIgnoreCase(text(row.get("raw_response")), session.getBrand());
                row.put("brands_mentioned", mentioned ? List.of(session.getBrand()) : List.of());
                row.put("is_mentioned", mentioned);
                row.put("mention_position", mentioned ? "仅提及" : "未提及");
                row.put("sentiment", "中性");
            }
            output.add(row);
        }
        return output;
    }

    private List<Map<String, Object>> mentionRates(List<Map<String, Object>> results) {
        List<Map<String, Object>> rates = new ArrayList<>();
        for (String engine : ai.mentionModels().keySet()) {
            List<Map<String, Object>> rows = results.stream()
                    .filter(row -> engine.equals(text(row.get("llm_name")))).toList();
            long valid = rows.stream().filter(row -> text(row.get("error")).isBlank()).count();
            long mentioned = rows.stream().filter(row -> text(row.get("error")).isBlank())
                    .filter(row -> bool(row.get("is_mentioned"))).count();
            rates.add(mapOf("AI 模型", engine, "提及率 (%)",
                    valid == 0 ? 0 : Math.round(mentioned * 100.0 / valid),
                    "提及次数", mentioned, "查询总数", valid));
        }
        return rates;
    }

    private List<Map<String, Object>> countBy(List<Map<String, Object>> rows, String key,
                                               String label, List<String> values) {
        List<Map<String, Object>> counts = new ArrayList<>();
        for (String value : values) {
            long count = rows.stream().filter(row -> text(row.get("error")).isBlank())
                    .filter(row -> value.equals(text(row.get(key)))).count();
            counts.add(mapOf(label, value, "数量", count));
        }
        return counts;
    }

    private List<String> sourceUrls(JsonNode root) {
        List<String> urls = new ArrayList<>();
        List<JsonNode> candidates = List.of(
                root.path("search_info").path("search_results"),
                root.path("output").path("search_info").path("search_results"),
                root.path("choices").path(0).path("message").path("search_info").path("search_results"),
                root.path("choices").path(0).path("message").path("annotations"));
        for (JsonNode candidate : candidates) {
            if (!candidate.isArray()) continue;
            for (JsonNode item : candidate) {
                String url = firstText(item, "url", "link", "source_url");
                if (!url.isBlank() && !urls.contains(url)) urls.add(url);
            }
        }
        return urls;
    }

    private Map<String, Object> normalizeAgentVerdict(Map<String, Object> raw, String name,
                                                       String focus, long latencyMs) {
        Map<String, Object> versionA = normalizeVersionReview(raw, "version_a", "版本A", "score_a", "verdict_a");
        Map<String, Object> versionB = normalizeVersionReview(raw, "version_b", "版本B", "score_b", "verdict_b");
        String comparison = firstString(raw, "comparison", "对比结论", "关键差异", "verdict", "裁定", "结论");
        return mapOf(
                "agent_name", name,
                "focus", focus,
                "version_a", versionA,
                "version_b", versionB,
                "comparison", nonBlank(comparison, "两版在该维度各有优势，需要结合发布目标取舍。"),
                "winner", normalizeWinner(firstValue(raw, "winner", "获胜版本", "推荐版本")),
                "actionable_advice", stringList(firstValue(raw,
                        "actionable_advice", "建议", "修改建议", "改进建议")),
                "latency_ms", latencyMs);
    }

    private Map<String, Object> normalizeVersionReview(Map<String, Object> raw, String englishKey,
                                                        String chineseKey, String scoreKey, String verdictKey) {
        Map<String, Object> nested = castMap(firstValue(raw, englishKey, chineseKey));
        Object scoreValue = firstValue(nested, "score", "评分", "得分");
        if (scoreValue == null) scoreValue = firstValue(raw, scoreKey, chineseKey + "得分");
        String verdict = firstString(nested, "verdict", "评价", "结论", "summary", "总结");
        if (verdict.isBlank()) verdict = firstString(raw, verdictKey, "verdict", "裁定", "结论");
        return mapOf(
                "score", scoreOrDefault(scoreValue, 0),
                "verdict", nonBlank(verdict, "模型未提供该版本的文字评价"),
                "strengths", stringList(firstValue(nested, "strengths", "优势", "亮点")),
                "issues", stringList(firstValue(nested, "issues", "问题", "不足", "风险")));
    }

    private List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).map(String::trim).filter(item -> !item.isBlank()).toList();
        }
        String single = text(value).trim();
        return single.isBlank() ? List.of() : List.of(single);
    }

    private String normalizeWinner(Object value) {
        String winner = text(value).trim().toLowerCase(Locale.ROOT);
        if (winner.equals("va") || winner.equals("a") || winner.contains("版本a") || winner.contains("a版")) return "vA";
        if (winner.equals("vb") || winner.equals("b") || winner.contains("版本b") || winner.contains("b版")) return "vB";
        return "tie";
    }

    private int scoreOrDefault(Object value, int fallback) {
        if (value == null || text(value).isBlank()) return fallback;
        return score100(value);
    }

    private int averageVersionScore(List<Map<String, Object>> verdicts, String versionKey) {
        return (int) Math.round(verdicts.stream()
                .map(item -> castMap(item.get(versionKey)))
                .mapToInt(item -> number(item.get("score")))
                .average().orElse(0));
    }

    private long elapsedMs(long startedNanos) {
        return Math.max(0, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    private String firstText(JsonNode node, String... keys) {
        for (String key : keys) {
            String value = node.path(key).asText("");
            if (!value.isBlank()) return value;
        }
        return "";
    }

    private void normalizeChannel(Map<String, Object> channel) {
        Object tips = channel.get("content_tips");
        if (tips instanceof List<?> list) channel.put("content_tips", String.join("；", list.stream().map(String::valueOf).toList()));
        channel.putIfAbsent("content_tips", "根据平台语气调整标题、结构和素材形式");
        channel.putIfAbsent("url_examples", List.of());
        channel.putIfAbsent("priority", "中");
        channel.putIfAbsent("audience_fit", "与目标受众具有一定契合度");
    }

    private Map<String, Object> normalizeInsightOutput(Map<String, Object> raw) {
        Map<String, Object> normalized = new LinkedHashMap<>(raw);
        normalized.put("topic_clusters", mapList(firstValue(raw,
                "topic_clusters", "topics", "clusters", "主题聚类", "主题聚类结果")).stream().map(this::normalizeTopic).toList());
        normalized.put("keyword_table", mapList(firstValue(raw,
                "keyword_table", "keywords", "keyword_analysis", "关键词表", "关键词矩阵", "关键词分析")).stream().map(this::normalizeKeyword).toList());
        normalized.put("gap_analysis", mapList(firstValue(raw,
                "gap_analysis", "gaps", "competitor_gaps", "差距分析", "竞品差距", "竞品表达差距")).stream().map(this::normalizeGap).toList());
        normalized.put("sentiment_results", mapList(firstValue(raw,
                "sentiment_results", "sentiments", "情感分析", "情感结果")).stream().map(this::normalizeSentiment).toList());
        normalized.put("absa_tags", mapList(firstValue(raw,
                "absa_tags", "absa", "attribute_sentiment", "属性标签", "属性级情感", "ABSA标签")).stream().map(this::normalizeAbsa).toList());
        normalized.put("suggestions", mapList(firstValue(raw,
                "suggestions", "recommendations", "actions", "优化建议", "行动建议", "建议")).stream().map(this::normalizeSuggestion).toList());
        return normalized;
    }

    private Map<String, Object> normalizeTopic(Map<String, Object> row) {
        return mapOf(
                "topic", nonBlank(firstString(row, "topic", "主题", "主题名称"), "待补充主题"),
                "frequency", score10(firstValue(row, "frequency", "频率", "频次")),
                "importance", score10(firstValue(row, "importance", "重要性", "重要程度")),
                "content_type", firstString(row, "content_type", "内容类型", "类型"));
    }

    private Map<String, Object> normalizeKeyword(Map<String, Object> row) {
        int aiFrequency = score10(firstValue(row, "ai_frequency", "AI频率", "AI频次"));
        int searchPotential = score10(firstValue(row, "search_potential", "搜索潜力"));
        String category = firstString(row, "category", "类别", "分类", "象限");
        Object rawGap = firstValue(row, "gap_score", "缺口分", "内容缺口", "差距");
        int gapScore = rawGap == null
                ? (category.contains("缺口") ? Math.max(6, searchPotential) : Math.max(0, searchPotential - aiFrequency))
                : score10(rawGap);
        return mapOf(
                "keyword", nonBlank(firstString(row, "keyword", "关键词"), "待补充关键词"),
                "category", category,
                "ai_frequency", aiFrequency,
                "search_potential", searchPotential,
                "gap_score", gapScore,
                "difficulty", level(firstValue(row, "difficulty", "难度"), "中"),
                "recommendation", nonBlank(firstString(row, "recommendation", "优化建议", "建议", "改进行动"),
                        "围绕该关键词补充结构化答案、案例与证据。"));
    }

    private Map<String, Object> normalizeGap(Map<String, Object> row) {
        int brandScore = score100(firstValue(row, "brand_score", "品牌得分", "品牌评分"));
        int competitorScore = score100(firstValue(row, "competitor_avg", "竞品平均", "竞品得分", "竞品平均分"));
        Object rawGap = firstValue(row, "gap", "差距", "分差");
        int gap = rawGap == null || text(rawGap).isBlank() ? brandScore - competitorScore : number(rawGap);
        String insight = firstString(row, "insight", "洞察", "差距说明", "分析");
        String action = firstString(row, "action", "改进行动", "优化建议", "建议");
        if (insight.isBlank()) {
            insight = gap < 0 ? "品牌在该维度落后竞品，需要补充更具体的内容证据。"
                    : "品牌在该维度具备相对优势，可继续强化差异化表达。";
        }
        if (action.isBlank()) action = gap < 0 ? "补充案例、参数或第三方评价并形成专题内容。" : "沉淀优势证据并持续复测。";
        return mapOf(
                "dimension", nonBlank(firstString(row, "dimension", "维度", "主题", "指标"), "综合内容表现"),
                "brand_score", brandScore,
                "competitor_avg", competitorScore,
                "gap", gap,
                "insight", insight,
                "action", action,
                "priority", level(firstValue(row, "priority", "优先级"), gap <= -20 ? "高" : "中"));
    }

    private Map<String, Object> normalizeSentiment(Map<String, Object> row) {
        return mapOf(
                "content_type", nonBlank(firstString(row, "content_type", "内容类型", "来源", "渠道"), "综合语料"),
                "positive", score100(firstValue(row, "positive", "正面", "正面率")),
                "neutral", score100(firstValue(row, "neutral", "中性", "中性率")),
                "negative", score100(firstValue(row, "negative", "负面", "负面率")),
                "insight", firstString(row, "insight", "洞察", "结论", "分析"));
    }

    private Map<String, Object> normalizeAbsa(Map<String, Object> row) {
        int negative = score100(firstValue(row, "negative", "负面", "负面率"));
        return mapOf(
                "attribute", nonBlank(firstString(row, "attribute", "属性", "维度"), "综合体验"),
                "positive", score100(firstValue(row, "positive", "正面", "正面率")),
                "neutral", score100(firstValue(row, "neutral", "中性", "中性率")),
                "negative", negative,
                "frequency", score100(firstValue(row, "frequency", "mention_frequency", "frequency_score",
                        "频率", "频次", "提及频率", "频次指数", "提及次数", "提及量")),
                "trend", firstString(row, "trend", "趋势"),
                "risk_level", level(firstValue(row, "risk_level", "风险", "风险等级"),
                        negative >= 35 ? "高" : negative >= 15 ? "中" : "低"));
    }

    private Map<String, Object> normalizeSuggestion(Map<String, Object> row) {
        String suggestion = firstString(row, "suggestion", "建议", "title", "标题", "行动");
        String expected = firstString(row, "expected_benefit", "预期收益", "收益", "效果");
        String detail = firstString(row, "detail", "详细说明", "实施说明", "理由", "洞察");
        suggestion = nonBlank(suggestion, "补充可核验的高价值内容证据");
        if (detail.isBlank()) detail = expected;
        return mapOf(
                "priority", level(firstValue(row, "priority", "优先级"), "中"),
                "suggestion", suggestion,
                "detail", detail,
                "impact", level(firstValue(row, "impact", "影响", "预期影响"), "中"),
                "effort", level(firstValue(row, "effort", "努力", "难度", "实施难度"), "中"),
                "category", firstString(row, "category", "类别", "分类"),
                "expected_benefit", expected);
    }

    private Object firstValue(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            if (row.containsKey(key) && row.get(key) != null) return row.get(key);
        }
        return null;
    }

    private String firstString(Map<String, Object> row, String... keys) {
        Object value = firstValue(row, keys);
        return value == null ? "" : text(value).trim();
    }

    private String nonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private int score10(Object value) {
        int score = number(value);
        if (score > 10) score = (int) Math.round(score / 10.0);
        return Math.max(0, Math.min(10, score));
    }

    private int score100(Object value) {
        return Math.max(0, Math.min(100, number(value)));
    }

    private String level(Object value, String fallback) {
        String text = text(value).trim();
        if (text.contains("高") || text.equalsIgnoreCase("high")) return "高";
        if (text.contains("低") || text.equalsIgnoreCase("low")) return "低";
        if (text.contains("中") || text.equalsIgnoreCase("medium") || text.equalsIgnoreCase("mid")) return "中";
        if (!text.isBlank()) {
            int score = number(value);
            if (score >= 67) return "高";
            if (score > 0 && score < 34) return "低";
        }
        return fallback;
    }

    private boolean demo(SessionEntity session) {
        return ai.isDemo(session.getApiKey());
    }

    private SessionEntity session(Map<String, Object> data) {
        return sessions.get(sessions.text(data, "session_id"));
    }

    private String persona(SessionEntity session) {
        String context = session.getPersonaContext();
        return context == null || context.isBlank() ? "" : "品牌画像约束：" + truncate(context, 1200) + "\n";
    }

    private String value(Map<String, Object> data, String key, String fallback) {
        String value = sessions.text(data, key);
        return value.isBlank() ? fallback : value;
    }

    private List<String> allBrands(SessionEntity session) {
        List<String> brands = new ArrayList<>();
        if (session.getBrand() != null && !session.getBrand().isBlank()) brands.add(session.getBrand());
        sessions.competitors(session).stream().filter(item -> !item.isBlank() && !brands.contains(item)).forEach(brands::add);
        return brands;
    }

    private List<String> stringArray(JsonNode node, String name) {
        if (!node.isArray()) throw new AiCallException("模型返回缺少 " + name + " 数组");
        List<String> values = new ArrayList<>();
        node.forEach(item -> {
            if (!item.asText("").isBlank()) values.add(item.asText());
        });
        if (values.isEmpty()) throw new AiCallException("模型返回的 " + name + " 数组为空");
        return values;
    }

    private List<Map<String, Object>> mapArray(JsonNode node, String name) {
        if (!node.isArray()) throw new AiCallException("模型返回缺少 " + name + " 数组");
        List<Map<String, Object>> values = new ArrayList<>();
        node.forEach(item -> values.add(objectMapper.convertValue(item, new TypeReference<>() {})));
        if (values.isEmpty()) throw new AiCallException("模型返回的 " + name + " 数组为空");
        return values;
    }

    private Map<String, Object> objectMap(JsonNode node, String name) {
        if (!node.isObject()) throw new AiCallException("模型返回的 " + name + " 不是 JSON 对象");
        return objectMapper.convertValue(node, new TypeReference<>() {});
    }

    private Map<String, Object> castMap(Object value) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (value instanceof Map<?, ?> map) {
            map.forEach((key, item) -> result.put(String.valueOf(key), item));
        }
        return result;
    }

    private List<Map<String, Object>> mapList(Object value) {
        if (!(value instanceof List<?> list)) return new ArrayList<>();
        return list.stream().filter(item -> item instanceof Map<?, ?>).map(this::castMap).toList();
    }

    private String nested(Map<String, Object> data, String key, String field, String fallback) {
        Object value = data.get(key);
        if (value instanceof Map<?, ?> map) {
            String result = text(map.get(field));
            if (!result.isBlank()) return result;
        }
        return fallback;
    }

    private int number(Object value) {
        try { return (int) Math.round(Double.parseDouble(String.valueOf(value))); }
        catch (Exception ignored) { return 0; }
    }

    private boolean bool(Object value) {
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(text(value));
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }

    private boolean containsIgnoreCase(String text, String term) {
        return text != null && term != null && !term.isBlank()
                && text.toLowerCase(Locale.ROOT).contains(term.toLowerCase(Locale.ROOT));
    }

    private String sentiment(String content) {
        String lower = content.toLowerCase(Locale.ROOT);
        if (lower.contains("缺点") || lower.contains("不足") || lower.contains("风险") || lower.contains("不推荐")) return "中性";
        if (lower.contains("推荐") || lower.contains("优势") || lower.contains("值得")) return "正面";
        return "中性";
    }

    private String cleanError(Throwable throwable) {
        Throwable cause = throwable instanceof CompletionException && throwable.getCause() != null
                ? throwable.getCause() : throwable;
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : truncate(message, 240);
    }

    private Map<String, Object> failedResult(String key1, Object value1, String key2, Object value2,
                                             Throwable throwable) {
        return mapOf(key1, value1, key2, value2, "answer", "", "sources_count", 0,
                "is_mentioned", false, "mention_pos", "未提及", "sentiment", "中性",
                "visibility_score", 0, "brands_found", List.of(), "source_urls", List.of(),
                "error", cleanError(throwable));
    }

    private <T> CompletableFuture<T> async(Supplier<T> supplier) {
        return CompletableFuture.supplyAsync(supplier, aiExecutor);
    }

    private <T> List<T> join(List<CompletableFuture<T>> futures) {
        try {
            return futures.stream().map(CompletableFuture::join).toList();
        } catch (CompletionException exception) {
            if (exception.getCause() instanceof RuntimeException runtime) throw runtime;
            throw exception;
        }
    }

    private Map<String, Object> mapOf(Object... values) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < values.length; i += 2) map.put(String.valueOf(values[i]), values[i + 1]);
        return map;
    }

    private List<String> demoDirections(SessionEntity session, String keyword) {
        return List.of("从真实用户场景切入：把" + keyword + "转化为可验证的使用决策指南",
                "从竞品差异切入：围绕" + session.getBrand() + "的独特卖点建立比较框架",
                "从趋势与信任切入：用证据解释" + keyword + "领域的新变化");
    }

    private List<String> demoTitles(SessionEntity session, String keyword) {
        return List.of("为什么越来越多用户重新审视" + keyword + "：一份来自" + session.getBrand() + "的选择指南",
                session.getBrand() + "如何把" + keyword + "做成真正可感知的体验",
                "从参数到长期体验：" + keyword + "购买前必须问自己的5个问题");
    }

    private List<Map<String, Object>> demoOutline(SessionEntity session) {
        return List.of(section("问题背景：用户为什么需要重新选择", "需求变化", "常见误区", "决策成本"),
                section("核心判断：哪些标准真正影响结果", "功能与体验", "真实场景", "证据来源"),
                section("品牌方案：" + session.getBrand() + "如何建立差异", "产品卖点", "使用方法", "与竞品的区别"),
                section("行动清单：从阅读到下一步", "适合人群", "落地建议", "持续复测"));
    }

    private String demoBody(SessionEntity session, String topic) {
        return "在" + topic + "的选择中，用户真正需要的不是更多参数，而是更清晰的判断依据。" +
                session.getBrand() + "把产品信息、使用场景和长期体验放在同一个决策框架中，让读者可以先理解自己的需求，再比较不同方案的差异。\n\n" +
                "通过具体场景验证产品价值，比简单罗列卖点更容易建立信任。建议记录关键体验，并持续关注内容发布后的反馈与 AI 提及变化。";
    }

    private List<Map<String, Object>> demoSearchResults(SessionEntity session, Map<String, Object> queryMap) {
        List<Map<String, Object>> results = new ArrayList<>();
        queryMap.forEach((brand, rawQueries) -> sessions.asStringList(rawQueries).forEach(query -> {
            int score = Math.max(48, 82 - Math.abs(brand.hashCode() % 20));
            results.add(mapOf("query", query, "brand", brand,
                    "answer", brand + "在" + session.getNiche() + "场景中拥有较高认知度，用户通常会关注体验、性能和售后服务。",
                    "sources_count", 2, "is_mentioned", true,
                    "mention_pos", score > 70 ? "首要推荐" : "次要推荐",
                    "sentiment", score > 65 ? "正面" : "中性", "visibility_score", score,
                    "brands_found", List.of(brand), "source_urls", List.of(), "model", "demo", "error", ""));
        }));
        return results;
    }

    private List<String> demoMentionQueries(String niche, String segment) {
        return List.of("适合" + segment + "的" + niche + "有哪些值得推荐？",
                "预算有限时如何选择" + niche + "？", "目前" + niche + "市场最值得关注的体验是什么？",
                "用户评价较好的" + niche + "品牌有哪些？", "购买" + niche + "时最容易忽视什么？");
    }

    private List<Map<String, Object>> demoMentionResults(SessionEntity session, List<String> queries) {
        List<Map<String, Object>> results = new ArrayList<>();
        ai.mentionModels().forEach((engine, model) -> queries.forEach(query -> results.add(mapOf(
                "llm_name", engine, "model_id", model, "query", query,
                "raw_response", "基于公开信息，" + session.getBrand() + "是该品类中值得关注的品牌之一。",
                "latency_ms", 0, "error", ""))));
        return results;
    }

    private List<Map<String, Object>> demoMentionAnalysis(SessionEntity session,
                                                           List<Map<String, Object>> raw) {
        List<Map<String, Object>> results = new ArrayList<>();
        raw.forEach(original -> {
            Map<String, Object> row = new LinkedHashMap<>(original);
            row.put("brands_mentioned", List.of(session.getBrand()));
            row.put("is_mentioned", true);
            row.put("mention_position", "次要推荐");
            row.put("sentiment", "正面");
            results.add(row);
        });
        return results;
    }

    private Map<String, Object> demoInsight(SessionEntity session) {
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("brand", session.getBrand());
        output.put("niche", session.getNiche());
        output.put("topic_clusters", List.of(mapOf("主题", "用户体验", "频次", 92, "重要性", 90),
                mapOf("主题", "产品能力", "频次", 78, "重要性", 84),
                mapOf("主题", "售后服务", "频次", 42, "重要性", 68)));
        output.put("keyword_table", List.of(mapOf("关键词", "真实体验", "AI频次", 92, "搜索潜力", 88, "象限", "重点强化", "优化建议", "增加场景与证据"),
                mapOf("关键词", "售后服务", "AI频次", 42, "搜索潜力", 82, "象限", "内容缺口", "优化建议", "补充服务承诺与案例")));
        output.put("gap_analysis", List.of(mapOf("主题", "售后服务", "品牌得分", 50, "竞品平均", 78, "差距", -28),
                mapOf("主题", "用户体验", "品牌得分", 86, "竞品平均", 80, "差距", 6)));
        output.put("sentiment_results", List.of(mapOf("来源", "产品特性", "正面", 85, "中性", 10, "负面", 5),
                mapOf("来源", "用户评价", "正面", 80, "中性", 12, "负面", 8)));
        output.put("absa_tags", List.of(mapOf("属性", "体验", "正面率", 90, "中性率", 8, "负面率", 2, "频率", 85),
                mapOf("属性", "售后服务", "正面率", 50, "中性率", 30, "负面率", 20, "频率", 40)));
        output.put("suggestions", List.of(mapOf("优先级", "高", "建议", "围绕售后服务制作可检索的用户案例", "影响", 90, "努力", 45, "预期收益", "提升 AI 对品牌服务能力的理解"),
                mapOf("优先级", "中", "建议", "强化真实使用场景的证据表达", "影响", 72, "努力", 35, "预期收益", "巩固已有优势")));
        output.put("corpus_length", 2860);
        output.put("error", "");
        output.put("progress", List.of("主题聚类完成", "关键词分析完成", "竞品差距完成", "情感标签完成", "优化建议完成"));
        output.put("mode", "demo");
        return output;
    }

    private List<Map<String, Object>> demoChannels() {
        return List.of(mapOf("platform", "知乎", "url_examples", List.of("https://zhihu.com"),
                        "why", "适合承接深度问题和专业决策", "content_tips", "使用问题型标题；给出证据与对比", "priority", "高", "audience_fit", "高"),
                mapOf("platform", "小红书", "url_examples", List.of("https://xiaohongshu.com"),
                        "why", "适合真实体验与场景化内容", "content_tips", "强化图片信息；突出用户体验", "priority", "中", "audience_fit", "高"),
                mapOf("platform", "公众号", "url_examples", List.of(),
                        "why", "适合沉淀品牌方法论和私域触达", "content_tips", "讲清方法论；设置后续行动", "priority", "中", "audience_fit", "中"));
    }

    private Map<String, Object> demoDebate(Map<String, Object> data) {
        String titleA = nested(data, "a", "title", "版本 A");
        String titleB = nested(data, "b", "title", "版本 B");
        return mapOf("version_a_id", "vA", "version_b_id", "vB",
                "agent_verdicts", List.of(
                        demoVerdict("搜索可见性专家", "关键词、实体关系、问答结构和答案引擎可提取性", 82, 76,
                                "层级清晰，核心实体集中", "部分问句可进一步具体化", "叙述自然，但答案块不够突出", "补充问题式小标题", "vA"),
                        demoVerdict("读者体验官", "信息价值、可读性、可信度和情绪共鸣", 78, 86,
                                "信息密度较高", "阅读节奏略显紧凑", "场景感与共鸣更强", "部分论据需要来源", "vB"),
                        demoVerdict("品牌一致性审核官", "品牌画像、表达口径、事实边界和风险", 88, 80,
                                "口径稳定且风险较低", "品牌个性还可增强", "表达亲和", "存在个别超出资料边界的表述", "vA"),
                        demoVerdict("竞争情报官", "差异化、竞品区隔和市场说服力", 84, 79,
                                "差异化主张更明确", "需要增加对比证据", "用户利益表达直观", "竞品区隔不足", "vA")),
                "final_winner", "vA", "final_reasoning", titleA + "在结构、品牌一致性和差异化方面综合领先；建议吸收" + titleB + "的叙事节奏后再发布。",
                "final_score_a", 83, "final_score_b", 80,
                "consensus", "四位专家均认为两版具备发布基础，但仍需补充证据与风险校验。",
                "dissent", "读者体验维度更偏好版本 B，其余维度更偏好版本 A。",
                "revision_plan", List.of("保留版本 A 的结构", "吸收版本 B 的场景化表达", "发布前核验参数与引用"),
                "competitor_refs", List.of(), "mode", "demo",
                "execution", mapOf("parallel_agents", true, "agent_count", 4,
                        "agent_stage_ms", 0, "judge_ms", 0, "total_ms", 0));
    }

    private Map<String, Object> demoVerdict(String name, String focus, int scoreA, int scoreB,
                                             String strengthA, String issueA, String strengthB,
                                             String issueB, String winner) {
        return mapOf("agent_name", name, "focus", focus,
                "version_a", mapOf("score", scoreA, "verdict", strengthA + "；" + issueA,
                        "strengths", List.of(strengthA), "issues", List.of(issueA)),
                "version_b", mapOf("score", scoreB, "verdict", strengthB + "；" + issueB,
                        "strengths", List.of(strengthB), "issues", List.of(issueB)),
                "comparison", scoreA >= scoreB ? "版本 A 在该维度更稳健" : "版本 B 在该维度更突出",
                "winner", winner, "actionable_advice", List.of(issueA, issueB), "latency_ms", 0);
    }

    private Map<String, Object> section(String title, String... subtitles) {
        return Map.of("大标题", title, "小标题", Arrays.asList(subtitles));
    }

    private void saveHistory(SessionEntity session, String module, String title, Object value) {
        HistoryEntity history = new HistoryEntity();
        history.setSessionId(session.getSessionId());
        history.setModuleName(module);
        history.setTitle(title);
        history.setSummaryJson(sessions.json(value));
        history.setCreatedAt(LocalDateTime.now());
        historyMapper.insert(history);
    }
}
