package com.molidx.shared

import kotlin.math.min

/**
 * 框选区域内的查词候选排序（纯本地，只在用户框选的 OCR 文本内提取）：
 * 专业性术语 > 高频/热门词 > 普通词组，兼顾英文/缩写/型号。
 * 用户再点选候选词后才发起解释请求，避免把整段文字直接塞给模型。
 */
object WordRanker {
    data class Candidate(val term: String, val score: Int)

    /** 常见界面噪声行：等级牌、时间戳、操作按钮、头像昵称时间等 */
    private val NOISE_LINES = listOf(
        Regex("^(?:LV|Lv|VIP|Vip)\\s*\\d+\\b.*$"),
        Regex("^\\d{1,2}[:：]\\d{2}$"),
        Regex("^.{1,18}\\s+\\d{1,2}[:：]\\d{2}$"),
        Regex("^(?:回复|分享|举报|收藏|点赞|赞|评论|发送|取消|确定|搜索|关注|已关注|粉丝|获赞|删除|编辑|更多|收起|展开|查看\\d+条回复|按热度|按时间)$"),
    )
    private val NOISE_TOKENS = listOf(Regex("^(?:LV|Lv|VIP|Vip)\\s*\\d+$"))

    /** 评论/聊天里的时间·地区·回复元信息行，例如「3小时前 · 广西 回复」 */
    private val META_LINE = Regex(
        "^\\d{1,3}\\s*(?:秒|分钟|小时|天|周|个月|月|年)前(?:\\s*[·•.,，、]\\s*.*)?$|" +
            "^\\d{1,3}\\s*\\d*\\s*(?:回复|赞|评论|分享|举报)$|" +
            "^(?:共)?\\d+\\s*条回复$|^\\d+人(?:参与|评论|点赞)$",
    )
    // 昵称标识要有边界，避免把 UPnP、粉丝经济等正文当成整行昵称。
    private val NICKNAME_BADGE = Regex("^(?:(?:群主|管理员|楼主|作者|UP主?|粉丝)(?:[\\s:：·•]+.*)?|LV\\s*\\d+.*)$")
    private val UI_ONLY_WORDS = setOf(
        "回复", "分享", "举报", "收藏", "点赞", "赞", "评论", "发送", "取消", "确定", "搜索",
        "关注", "已关注", "粉丝", "获赞", "删除", "编辑", "更多", "收起", "展开",
        "大家都在搜", "相关搜索", "AI解析", "选择要查的词", "按热度", "按时间", "查看回复", "条回复",
    )

    /**
     * 按 OCR 行提取候选：先剔除聊天/评论界面里的昵称等级、时间戳、操作栏等噪声行，
     * 只把真正像发言/评论/气泡的内容交给 rank，避免“LV39、奔忙、火钳”这类词混入。
     */
    fun rankFromLines(lines: List<String>, limit: Int = 8, seeds: List<String> = emptyList()): List<String> {
        val cleaned = lines.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return emptyList()
        // 元信息行（时间/地区/回复）本身是噪声，它紧邻的上一行通常是昵称或等级牌，也一并剔除。
        val drop = BooleanArray(cleaned.size)
        for (i in cleaned.indices) {
            if (isMetaLine(cleaned[i])) {
                drop[i] = true
                if (i > 0 && isNicknameLike(cleaned[i - 1])) drop[i - 1] = true
            }
        }
        val content = cleaned.filterIndexed { i, line -> !drop[i] && !isUiNoiseLine(line) }
        val fallback = cleaned.filterNot { isUiNoiseLine(it) }
        val source = (if (content.isNotEmpty()) content else fallback).joinToString("\n")
        if (source.isBlank()) return emptyList()
        return rank(source, limit, seeds)
    }

    /** 单行是否属于聊天/评论界面的 UI 噪声 */
    fun isUiNoiseLine(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty()) return true
        // 没有任何文字（纯数字、emoji、符号）的行不承载可查的词
        if (!s.any { it.isLetter() }) return true
        if (NOISE_LINES.any { it.matches(s) }) return true
        if (isMetaLine(s)) return true
        if (NICKNAME_BADGE.matches(s)) return true
        if (s in UI_ONLY_WORDS) return true
        if (s.contains(Regex("\\b(?:LV|Lv|VIP|Vip)\\s*\\d+\\b"))) return true
        return false
    }

    /** 评论时间/地区/操作等元信息行 */
    fun isMetaLine(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty()) return false
        if (META_LINE.matches(s)) return true
        if (Regex("^\\d{1,3}\\s*(?:秒|分钟|小时|天|周|月|年)前").containsMatchIn(s) &&
            (s.contains("回复") || s.contains("·") || s.contains("•") || s.length <= 12)
        ) return true
        return false
    }

    /** 像昵称/等级牌而不是正文：短、无句读、不是已知术语 */
    private fun isNicknameLike(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty() || s.length > 16) return false
        if (s.any { it in "，。！？；：,.!?;:" }) return false
        if (s in TECH_TERMS || s in HOT_TERMS) return false
        return true
    }

    private fun isNoiseToken(term: String): Boolean {
        if (NOISE_TOKENS.any { it.matches(term) }) return true
        if (term.startsWith("http://", true) || term.startsWith("https://", true)) return true
        return false
    }

    private val TECH_TERMS: Set<String> by lazy {
        setOf(
            // 数学
            "函数", "极限", "导数", "微分", "积分", "定积分", "不定积分", "微分方程", "级数", "收敛", "发散",
            "概率", "期望", "方差", "正态分布", "矩阵", "行列式", "向量", "特征值", "特征向量", "线性代数",
            "方程", "方程组", "不等式", "多项式", "复数", "映射", "数列", "排列组合", "二项式", "解析几何",
            "三角函数", "对数", "指数函数", "幂函数", "导数公式", "洛必达法则", "泰勒展开", "傅里叶变换", "拉普拉斯变换",
            // 物理
            "牛顿定律", "动量", "动能", "势能", "机械能", "万有引力", "电磁感应", "电场", "磁场", "电流", "电压",
            "电阻", "电容", "电感", "库仑定律", "洛伦兹力", "安培力", "波动", "折射", "衍射", "干涉", "相对论",
            "量子力学", "热力学", "熵", "压强", "浮力", "杠杆", "加速度", "向心力", "简谐运动",
            // 化学
            "化学键", "共价键", "离子键", "氧化还原", "催化剂", "电解", "电离", "水解", "平衡常数", "摩尔",
            "物质的量", "有机化学", "官能团", "酯化反应", "加成反应", "取代反应", "消去反应", "聚合物", "同分异构",
            // 生物
            "细胞", "细胞膜", "细胞核", "线粒体", "叶绿体", "染色体", "基因", "DNA", "RNA", "蛋白质", "氨基酸",
            "酶", "光合作用", "呼吸作用", "有丝分裂", "减数分裂", "遗传", "变异", "进化", "生态系统", "食物链",
            "种群", "群落", "免疫", "抗原", "抗体", "激素", "神经", "突触", "反射弧", "ATP",
            // 计算机
            "算法", "数据结构", "复杂度", "时间复杂度", "空间复杂度", "排序", "递归", "动态规划", "贪心",
            "链表", "数组", "栈", "队列", "哈希表", "二叉树", "图论", "最短路径", "深度优先", "广度优先",
            "神经网络", "深度学习", "机器学习", "梯度下降", "反向传播", "过拟合", "正则化", "卷积", "注意力机制",
            "Transformer", "数据库", "操作系统", "进程", "线程", "死锁", "虚拟内存", "协议", "HTTP", "TCP", "IP",
            "API", "缓存", "编译", "解释器", "多态", "继承", "封装", "接口", "并发", "异步", "分布",
            // 通用学科术语
            "定义域", "值域", "单调性", "奇偶性", "周期性", "对称轴", "渐近线", "极值", "最值", "零点",
            "充分条件", "必要条件", "充要条件", "公理", "定理", "推论", "证明", "反证法", "归纳法",
            "市场经济", "供求关系", "价格弹性", "通货膨胀", "机会成本", "边际效用", "比较优势", "汇率", "利率",
            "国家职能", "政权", "民主", "法治", "宪法", "改革开放", "生产力", "生产关系", "社会主要矛盾",
            "修辞手法", "比喻", "拟人", "排比", "夸张", "对偶", "设问", "反问", "借代", "通感", "象征",
            "论证方法", "中心论点", "论据", "论证", "说明方法", "描写方法", "记叙文", "议论文", "散文", "小说",
            "主旨", "意境", "意象", "表现手法", "结构", "线索",
        )
    }

    private val HOT_TERMS: Set<String> by lazy {
        setOf(
            "学习", "考试", "高考", "中考", "考研", "成绩", "答案", "题目", "解题", "复习", "笔记", "知识",
            "老师", "学生", "大学", "专业", "课程", "论文", "实验", "研究", "分析", "总结", "理解", "记忆",
            "时间", "效率", "方法", "技巧", "计划", "目标", "习惯", "专注", "压力", "焦虑", "动力", "坚持",
            "苹果", "手机", "电脑", "网络", "互联网", "人工智能", "大数据", "云计算", "芯片", "半导体",
            "新能源", "电池", "光伏", "汽车", "机器人", "航天", "卫星", "火箭", "基因编辑", "疫苗",
            "经济", "金融", "股票", "基金", "投资", "消费", "市场", "就业", "教育", "医疗", "健康",
            "电影", "音乐", "游戏", "动漫", "小说", "篮球", "足球", "运动", "旅行", "美食", "咖啡", "奶茶",
            "环保", "气候", "能源", "碳中和", "生态", "城市", "交通", "地铁", "高铁", "自动驾驶",
            "版权", "专利", "创新", "创业", "管理", "营销", "设计", "审美", "文化", "历史", "哲学",
            "心理", "情绪", "社交", "沟通", "家庭", "友情", "爱情", "成长", "梦想", "未来",
        )
    }

    private val STOP_WORDS: Set<String> by lazy {
        setOf(
            "我们", "你们", "他们", "她们", "它们", "自己", "大家", "这个", "那个", "这些", "那些", "这样", "那样",
            "什么", "怎么", "怎样", "为什么", "哪里", "哪个", "谁", "多少", "几", "一个", "一些", "一下", "一种",
            "可以", "可能", "应该", "需要", "必须", "能够", "已经", "正在", "还是", "就是", "不是", "没有", "因为",
            "所以", "但是", "然后", "而且", "或者", "以及", "如果", "虽然", "不过", "因此", "于是", "为了", "关于",
            "对于", "通过", "进行", "使用", "作为", "成为", "感觉", "觉得", "知道", "看到", "听到", "想到", "时候",
            "现在", "今天", "明天", "昨天", "后来", "以前", "以后", "开始", "结束", "一起", "一定", "一直", "老师",
            "这里", "那里", "怎么样", "是不是", "有没有", "能不能", "会不会", "好的", "好的吧", "谢谢", "你好",
        )
    }

    private val PARTICLES = "的了着过吗呢吧啊呀哦嘛和与及或在是有为把被就都也很还又再才"

    private const val TRIM_CHARS = "，。；：！？、（）()[]【】\"“”‘’.,;:!?-_"

    fun rank(text: String, limit: Int = 8, seeds: List<String> = emptyList()): List<String> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        val score = LinkedHashMap<String, Int>()
        val canonical = HashMap<String, String>()
        fun add(term: String, s: Int) {
            val key = term.trim()
            if (key.length !in 1..24) return
            if (key.length > 10 && key.any { it.code > 0x7F }) return
            if (!isTermLike(key)) return
            if (key in STOP_WORDS) return
            if (isNoiseToken(key)) return
            // 候选必须来自选区文本本身，防止分词器输出或空格残片越界
            if (t.indexOf(key) < 0) return
            // 大小写不敏感去重：只保留先出现的写法，分数取最高
            val norm = key.lowercase()
            val existing = canonical[norm]
            if (existing == null) {
                canonical[norm] = key
                score[key] = s
            } else {
                score[existing] = maxOf(score[existing] ?: Int.MIN_VALUE, s)
            }
        }
        fun occurrences(term: String): Int {
            var n = 0
            var idx = t.indexOf(term)
            while (idx >= 0) {
                n++
                idx = t.indexOf(term, idx + 1)
            }
            return n
        }

        // 1) 英文学术/技术词、缩写与型号
        Regex("[A-Za-z][A-Za-z0-9+#._-]{1,}").findAll(t).forEach { m ->
            val w = m.value.trim('.', '-', '_')
            if (w.length >= 2) {
                val base = if (w.uppercase() == w) 12 else 8
                add(w, base + min(occurrences(w), 4) * 2)
            }
        }
        Regex("\\b[0-9]+[A-Za-z][A-Za-z0-9-]*\\b").findAll(t).forEach { m ->
            add(m.value, 7 + min(occurrences(m.value), 3) * 2)
        }

        // 2) 已知专业术语 / 热门词（可以在长句中被精确找到）
        for (term in TECH_TERMS) {
            if (t.contains(term)) add(term, 18 + min(occurrences(term), 4) * 3)
        }
        for (term in HOT_TERMS) {
            if (t.contains(term)) add(term, 11 + min(occurrences(term), 4) * 2)
        }

        // 3) 真正的分词结果（Android 侧由 ICU BreakIterator 给出；测试可显式传入）
        //    只信任完整的分词，不再用 2~4 字滑窗制造「险包坐」这种碎片。
        val seedWords = seeds.map { it.trim { c -> c.isWhitespace() || c in TRIM_CHARS } }
            .filter { it.length in 1..16 && isTermLike(it) && it !in STOP_WORDS }
            .filterNot { isNoiseToken(it) }
            .filterNot { it in UI_ONLY_WORDS }
            .filterNot { it.first() in PARTICLES || it.last() in PARTICLES }
            .filterNot { it.length > 8 && it.any { c -> c.code > 0x7F } }
        val hasSeeds = seedWords.isNotEmpty()
        for (w in seedWords) {
            if (w in TECH_TERMS || w in HOT_TERMS) continue
            if (w.length == 1 && w !in TECH_TERMS) continue
            if (w.all { it.isDigit() }) continue
            val base = when (w.length) {
                1 -> 4
                2 -> 7
                3 -> 9
                else -> 8
            }
            val lengthBonus = if (w.length in 2..4 && w.any { it.code > 0x7F }) 1 else 0
            add(w, base + min(occurrences(w), 4) * 2 + lengthBonus)
        }

        // 4) 只在没有分词结果时兜底：中文连续片段按 2~4 字滑窗 + 标点切段
        if (!hasSeeds) {
            Regex("[\\u3400-\\u9fff]{2,}").findAll(t).forEach { mr ->
                val run = mr.value
                for (len in 2..4) {
                    if (run.length < len) continue
                    for (i in 0..run.length - len) {
                        val w = run.substring(i, i + len)
                        if (w in STOP_WORDS) continue
                        if (w.first() in PARTICLES || w.last() in PARTICLES) continue
                        if (w in TECH_TERMS) continue
                        if (w in HOT_TERMS) continue
                        val freq = min(occurrences(w), 4)
                        add(w, 3 + freq * 2 + if (len >= 3) 1 else 0)
                    }
                }
            }
            t.split(Regex("[\\s,.;:!?，。；：！？、（）()\\[\\]【】\"“”‘’]+"))
                .map { it.trim() }
                .filter { it.length in 2..16 && isTermLike(it) }
                .forEach { seg ->
                    val base = when {
                        seg.any { it.isLetter() && it.code < 128 } -> 7
                        seg.length in 2..6 -> 5
                        else -> 2
                    }
                    add(seg, base)
                }
        }

        val ranked = score.entries
            .map { Candidate(it.key, it.value) }
            .sortedWith(
                compareByDescending<Candidate> { it.score }
                    .thenByDescending { it.term.length in 2..6 }
                    .thenBy { t.indexOf(it.term) }
                    .thenBy { it.term },
            )
        // 如果已有高分的专业/热门词，避免用其子串或包含它的普通长片段占满列表
        val picked = mutableListOf<Candidate>()
        for (c in ranked) {
            if (picked.size >= limit) break
            val dominated = picked.any { p ->
                p.score >= c.score + 6 && (p.term.contains(c.term)) && p.term.length > c.term.length
            }
            if (!dominated) picked.add(c)
        }
        val out = picked.map { it.term }.distinct()
        if (out.isNotEmpty()) return out
        // 单字种子或被过滤行的种子可能一个都没入选。只按原文标点切出完整片段，不再滑窗造词。
        return t.split(Regex("[\\s\\p{P}]+"))
            .map { it.trim() }
            .filter { isTermLike(it) && !isUiNoiseLine(it) }
            .distinct()
            .take(limit)
    }
}
