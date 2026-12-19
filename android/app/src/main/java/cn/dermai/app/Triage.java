package cn.dermai.app;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline intake. Only pass this pet's own user messages, one per line, oldest
 * first. Never include assistant text, retrieved content or model output.
 * See android/CARE.md for the risk levels, limits and clinical references.
 */
public final class Triage {
    private Triage() {}

    public static final class Result {
        public final int level;
        public final String title, summary, care, question;
        public final String[] tags;

        private Result(int level, String title, String summary, String care,
                       String question, Set<String> tags) {
            this.level = level;
            this.title = title;
            this.summary = summary;
            this.care = care;
            this.question = question;
            this.tags = tags.toArray(new String[0]);
        }
    }

    private enum Prompt {
        NONE(""),
        EXPOSURE("它已经接触、舔到或用过这种药了吗？"),
        SPECIES("这次是猫咪还是狗狗？"),
        SYMPTOM("哪里不舒服，皮肤看上去有什么变化？"),
        WELLNESS("它的精神和食欲都和平时一样吗？"),
        PROGRESS("患处最近有扩大或变严重吗？"),
        DURATION("最早是什么时候发现的？"),
        ITCH("它会反复抓挠、舔咬或蹭这里吗？"),
        PARASITE("上次体外驱虫大概是什么时候？");
        final String text;
        Prompt(String text) { this.text = text; }
    }

    // These keys must stay in sync with the fixed vocabulary in network.mjs.
    private enum Sign {
        ITCH("itch", "瘙痒或舔抓", "瘙?痒|抓挠|挠|搔|抓(?:耳|头|脸|身|肚|皮|脖|尾|毛|破|个不停)|舔(?!了?药|食|水|到药)|啃[脚爪腿]|抓个不停|蹭(?:脸|头|墙|地)|(?:反复|总是?|一直|频繁)抓|甩头"),
        LOSS("loss", "掉毛", "掉[了一小大片块点些很多好几撮的部分]{0,8}毛|毛(?:发)?(?:掉|脱落)|脱毛|秃|没毛|无毛|毛发稀疏|断毛"),
        RED("red", "泛红或起疹", "发红|泛红|红(?:肿|点|斑|疹|印|包|色|了|的|一片|一块|红|$)|起疹|皮疹|湿疹|小红|有点红|皮肤红|变红"),
        FLAKES("flakes", "起屑或结痂", "皮屑|头屑|白屑|掉屑|鳞屑|脱屑|脱皮|起皮|皮痂|结了?[痂疤]|结了?一层痂|油腻"),
        WET("wet", "渗出或异味", "渗[液出水脓血]|脓[包疱液水肿]|流脓|化脓|有脓|冒脓|出脓|流黄水|流水|出水|溃烂|湿漉漉|黏糊糊|异味|恶臭|臭味|发臭|很臭|好臭|分泌物"),
        LUMP("lump", "皮肤隆起", "包块|肿块|肿物|肿包|肿瘤|硬块|硬包|疙瘩|鼓包|凸起|结节|肉瘤|小包|(?:长|摸到|有)了?[一几]?个包"),
        EAR("ear", "耳部", "耳朵|耳后|耳根|耳道|耳廓|耳垢|耳屎|耳螨|耳边|耳尖|甩头|抓耳|挠耳|外耳"),
        PAW("paw", "爪部", "爪|脚|趾间|指缝|肉垫|脚垫|脚底"),
        WOUND("wound", "皮肤破损", "破皮|破损|伤[口痕]|[咬抓擦烫烧]伤|皮破了|刮破|咬出血|[咬抓挠舔]破|破了|[流出]了?(?:一点)?血|溃[疡烂]|裂口"),
        PARASITE("parasite", "寄生虫线索", "跳蚤|虱子|蜱虫|螨虫|耳螨|疥螨|虫咬|虫叮|有虫|寄生虫"),
        RING("ring", "环形斑或真菌疑虑", "环形|圆形|圆斑|圆圆的|圆圈|一圈|[猫狗][癣藓]|真菌|皮癣|皮肤癣");

        final String key, label;
        final Pattern match;
        Sign(String key, String label, String expression) {
            this.key = key;
            this.label = label;
            this.match = pattern(expression);
        }
    }

    private enum Danger {
        BREATH("呼吸或黏膜颜色异常", "呼吸(?:看起来|变得|突然|开始|特别|有点|有些|很|非常|比较|越来越|好像|明显){0,3}"
            + "(?:困难|急促?|费[劲力]|吃力|艰难|不太?畅|不上来|不太?顺|微弱|喘不过来|快|不正常|停止|异常|不了|不过来|不对劲)"
            + "|(?:不能|无法|没法|停止|不再|不)呼吸|没(?:有)?呼吸(?=了|心跳|$)|喘不[上过]?来?气|喘不[过上]来|气喘不上来|喘气?很?费[劲力]|喘得(?:很快|很急|厉害|很厉害)|喘气(?:急促?|很快|困难)|喘不上来|呼吸.{0,3}(?:很快|上不来气|声音异常)|气短|窒息"
            + "|牙龈(?:变|呈|很|发)?(?:紫|白|蓝|苍白)|舌头(?:发|变)?[紫蓝]|发绀"),
        SWELL("面部肿胀或风团", "(?:脸(?:部|颊|蛋|两边)?|面部|嘴(?:巴|唇|边|周围?)?|口鼻|鼻子|眼皮|眼睑|眼周|眼睛|喉咙|喉头|舌头|脖子)"
            + "(?:突然|忽然|一下子|整个|都|有些|好像|有点|红|变|发|很|开始|也|明显|刚刚|迅速|又|变得|一下|已经|现在|越来越|起来){0,5}肿"
            + "|肿了?[整半]?[张边]?脸|荨麻疹|风团"),
        NEURO("意识、行动或神经异常", "虚脱|倒地|倒下了|突然(?:倒下|瘫软)|昏[厥迷倒]|晕倒|休克|叫不醒|不省人事|没(?:有)?意识|失去意识|意识(?:不清|异常|模糊|丧失)"
            + "|抽搐|抽筋不停|癫痫发作|站不(?:起来|稳|住)|爬不起来|走路(?:摇晃|困难|不稳)|无法(?:站立|行走)|不能(?:站立|行走)|走不了路|失去平衡|全身无力|浑身发抖|四肢无力|极度(?:虚弱|嗜睡)|(?:彻底|完全)没(?:有)?精神|(?:全身|一直)(?:颤抖|发抖)|没有反应|毫无反应"),
        TRAUMA("严重受伤、剧痛或持续出血", "大量[出流]血|血流不止|[流出]血不止|大出血|血(?:止|流个|流)不[住停]|一直[出流]血|止不住血|血.{0,6}止不住|血一直流|一直在流血|流了很多血|被车撞|严重[烫烧]伤|剧烈疼痛|剧痛|疼[得到]惨叫|高处坠落"),
        POISON("可能接触有害物质", "中毒|误[食服吞舔用]|吃了老鼠药|吞[下了]毒|舔[了到食].{0,6}(?:药|杀虫剂|消毒液)"),
        OTHER("其他急症信号", "尿不出|排尿困难|无法排尿|(?:肚子|腹部)(?:突然|迅速)(?:鼓起来|胀大|肿大)|吐个不停|反复干呕|不停地?呕吐|反复呕吐|打滚惨叫");
        final String reason;
        final Pattern match;
        Danger(String reason, String expression) {
            this.reason = reason;
            this.match = pattern(expression);
        }
    }

    private static Pattern pattern(String expression) { return Pattern.compile(expression); }
    private static boolean hit(Pattern p, String text) { return p.matcher(text).find(); }

    private static final Pattern CLAUSE = pattern("[，,。；;！!？?\\n]|但是?|可是|然而|只是|随后|然后|却|同时|而且");
    private static final Pattern HYPOTHETICAL = pattern("(?:要是|假如|如果|万一|比如|例如|预防|什么叫|什么是|会不会导致|会引起|会让).{0,8}$");
    private static final Pattern DENIED = pattern("(?:没有|未见|未曾|否认|并无|无|没|不是|不再|未|不|有无|是否|有没有)"
        + "(?:出现过?|发现|看到|发生|伴有?|怎么|太|再|见到?|觉得|明显的?|严重的?|任何|一点|很|特别|皮肤|持续|经常|一直|频繁|现在|反复|过|[给让](?:我家|小)?(?:猫咪?|狗狗?|犬|它)){0,4}$");
    private static final Pattern DENIED_AFTER = pattern("^(?:是什么意思|是什么症状|是什么样|指什么|怎么预防|并没有|也没有|都没有|均无|未出现|没出现|没有$|不存在$)");
    private static final Pattern NEGATIVE_LIST = pattern("(?:没有|未见|否认|无|没|不)(?:出现|发生|明显|任何)?"
        + "(?:红肿|肿胀|瘙痒|疼痛|破皮|流脓|出血|渗[液出]|伤口|发红|扩散|脸肿|脸部肿胀|面部肿胀|呼吸困难|呼吸急促|抽搐|虚脱|倒地|呕吐|发烧|发热|精神不佳|食欲下降|痒|疼|痛|抓挠|舔咬|挠|抓|舔|红|肿)$");
    private static final Pattern LIST = pattern("[、或和及与/]|以及|或者");
    private static final Pattern LIST_SUFFIX = pattern("^[、或和及与/].{1,18}(?:都没有|均无|都未出现)");
    private static final Pattern SPACE = pattern("[\\s\\u200b]+");
    private static final Pattern FINAL_PUNCT = pattern("[。！？!?~]+$");

    private static boolean negated(String before, String after) {
        if (before.endsWith("是不是") || before.endsWith("不确定有没有") || before.endsWith("不确定是否")) return false;
        if (hit(DENIED, before) || hit(DENIED_AFTER, after) || hit(LIST_SUFFIX, after)) return true;
        if (before.isEmpty() || "、或和及与/".indexOf(before.charAt(before.length() - 1)) < 0) return false;
        String[] list = LIST.split(before);
        return list.length > 0 && hit(NEGATIVE_LIST, list[0]);
    }

    private static boolean positive(String part, Pattern p) {
        Matcher m = p.matcher(part);
        while (m.find()) {
            String before = part.substring(Math.max(0, m.start() - 30), m.start());
            String after = part.substring(m.end(), Math.min(part.length(), m.end() + 24));
            if (!hit(HYPOTHETICAL, before) && !negated(before, after)) return true;
        }
        return false;
    }

    private static final Pattern CAT_BREATH = pattern("张着?[嘴口]巴?(?:在|大口)?(?:喘|呼吸)|张口喘气");
    private static final Pattern UNWELL = pattern("没(?:有)?(?:什么)?精神(?!不好|不振|差|不佳|问题|异常|不正常)|精神(?:不佳|萎靡|状态差)"
        + "|(?:精神(?:状态)?|食欲|胃口|状态|吃喝)(?:明显|有点|有些|很|非常|都|也|变得|变|挺|确实|比较){0,3}"
        + "(?:差|下降|不好|不振|减退|变差|异常|不正常|有变化|不一样|不对劲|不太好|不太正常)"
        + "|不(?:怎么|肯|愿意)?[吃喝]|吃得少|拒食|不爱吃|没(?:有)?食欲(?!下降|不好|不振|减退|差|异常|不正常)|没胃口|嗜睡|发烧|发热|高烧|呕吐|吐了|呕了|拉稀|蔫了|精神或食欲有变化");
    private static final Pattern WORSE = pattern("(?:迅速|快速|明显|不断|正在|很快|越来越|突然|持续|仍)?(?:扩散|扩大|蔓延|加重|恶化|变大|扩展)"
        + "|越来越(?:大|多|严重|红)|变多|长得快|范围更大|遍布|大面积|全身.{0,4}(?:红|痒|掉毛)|疼痛?|痛(?!药)|一碰就叫|[挠抓]个不停|不停地?[挠抓]|抓得厉害|挠得厉害|痒得厉害|抓到流血|不让碰|歪头|无法睁眼|眼睛睁不开|跛行");
    private static final Pattern WELL = pattern("(?:精神|食欲|状态|胃口|吃喝|吃饭).{0,8}(?:正常|还好|不错|挺好|很好|如常|照常|没变|可以|跟平时一样)|能吃能[玩喝睡]|精神好|食欲好|都正常|吃得好");
    private static final Pattern BOTH = pattern("精神.{0,8}(?:食欲|吃喝|胃口|吃饭)|(?:食欲|吃喝|胃口|吃饭).{0,8}精神|能吃能玩|都正常");
    private static final Pattern STABLE = pattern("没(?:有)?(?:明显)?(?:变化|变大|扩散|扩大|加重|恶化|进展)|未见?(?:扩大|加重|扩散)|[无不](?:明显)?(?:变化|扩散|扩大)|稳定|没变|差不多|好转|变小|正在恢复|范围不变");
    private static final Pattern PERIOD = pattern("[0-9一两二三四五六七八九十几半多]{1,6}个?多?(?:小时|天|日|周|星期|礼拜|月|年)(?!龄|大)|今天|刚才|刚刚|刚发现|昨天|前天|今早|昨晚|今晨|上周|这几天|很久|反复|好久|长期");
    private static final Pattern RECENT = pattern("今天|刚才|刚刚|刚发现|今早|今晨|半天|^[一1]天内?$|^[一两二三四五六七八九几1-9]小时$");
    private static final Pattern LONG = pattern("反复|多天|很久|长期|[0-9]{2,3}天|[2-9两二三四五六七八九十几]天|周|星期|月|年");
    private static final Pattern DEWORM = pattern("驱虫|驱过虫|驱了虫|没驱|没做过体外");
    private static final Pattern NOT_ONSET = pattern("疫苗|年龄|岁|月龄|个月大|年前养");
    private static final Pattern MILD = pattern("一点|轻微|少量|有点|一小块|一小片");
    private static final Pattern MARKED = pattern("很严重|很厉害|剧烈|特别多|越来越严重|非常严重|大块|大片");
    private static final Pattern NO_ITCH = pattern("(?:没(?:有)?|未见|无|不)(?:明显|任何|怎么)?(?:痒|瘙痒|抓挠|挠|舔咬|搔抓)|(?:痒|瘙痒|抓挠)(?:都没有|没有|不存在)$");
    private static final Pattern UNCERTAIN_ITCH = pattern("痒不痒|不(?:知道|确定).{0,5}(?:痒|挠|舔)");
    private static final Pattern YES = pattern("^(?:有|有的|有点|是|是的|会|会的|嗯|对|对的|是啊)$");
    private static final Pattern NO = pattern("^(?:无|没|没有|不是|否|不会|还没有|都没有|没有的|没了|没有啊)$");
    private static final Pattern SKIP = pattern("^(?:不清楚|不确定|不知道|说不清|没注意|不记得|看不清|不太清楚|跳过|暂不回答|不知道了)$");
    private static final Pattern OK = pattern("^(?:还好|正常|挺好|和平时一样|一样|很好|没变|是|是的)$");
    private static final Pattern POOR = pattern("^(?:不好|不太好|变差了|不正常|变了|不一样|不是)$");
    private static final Pattern NO_CHANGE = pattern("^(?:不变|一样|没什么变化|没变|没有变化|没变化)$");
    private static final Pattern OFTEN = pattern("^(?:经常|偶尔|很少|有时)$");
    private static final Pattern OTHER_PET = pattern("^(?:其他宠物|兔子|仓鼠|鹦鹉|刺猬|豚鼠|乌龟)|(?:我家|是一只|我养的)(?:的|小)?(?:兔子?|仓鼠|鹦鹉|刺猬|豚鼠|乌龟)");
    private static final String PRODUCT = "(?:专用|用的?|的|使用的|吃的|抹的|涂的|滴的|专属|用过的|[吃用]剩下?的|的专用|外用|驱虫|皮肤){0,3}(?:药|滴剂|驱虫|喷雾|洗剂|除蚤|杀虫|皮肤膏|止痒|防蚤)";
    private static final Pattern DOG_PRODUCT = pattern("(?:狗狗?|狗子|犬)" + PRODUCT);
    private static final Pattern CAT_PRODUCT = pattern("猫咪?" + PRODUCT);
    private static final Pattern RISKY = pattern("人(?:类|类用|用|吃)?的?(?:退烧|止痛|消炎|外用|感冒|皮肤)?药|布洛芬|对乙酰氨基酚|扑热息痛|阿司匹林|氯菊酯|扑灭司林|杀虫剂|老鼠药|萘普生|跨物种|猫狗混用");
    private static final Pattern MED = pattern("药|用什么|能涂|能擦|能抹|剂量|抗生素|激素|喷剂|处方|怎么涂|怎么抹");
    private static final String ACTION = "(?:用|吃|服|涂|滴|擦|抹|喂|舔|碰|接触|喷|吞|蹭)";
    private static final Pattern DENY_EXPOSURE = pattern("(?:还|并)?(?:没[有]?|未|不曾)(?:给.{0,4})?" + ACTION);
    private static final Pattern EXPOSED = pattern("(?:已经|刚刚?)(?:给.{0,4})?" + ACTION + "(?![没未])|"
        + ACTION + "(?:过|了|到|完)(?!的)|误用|[吃吞喂](?:下|进|入)|[擦涂抹滴喷][在上]|接触到|沾到|沾了");
    private static final Pattern RISK_BARE = pattern("[吃喂服吞].{0,3}(?:布洛芬|对乙酰氨基酚|扑热息痛|阿司匹林|老鼠药|萘普生)");
    private static final Pattern PLAN = pattern("要不要|能不能|可以|能用|能吃|是否|想给|准备给|打算|如果|怎么|吗");
    private static final Pattern SPREAD = pattern("传染|传给|会不会传|人也会得|隔离");
    private static final Pattern CAUSE = pattern("什么病|是什么|为什么|可能[是哪]|会不会是|病因|怎么回事");
    private static final Pattern WHEN = pattern("医院|就医|严重吗|要紧吗|要去看|多久看");
    private static final Pattern HOW = pattern("怎么办|怎么处理|护理|如何处理|怎么清理|洗澡");

    private static final class Intake {
        String species;
        final Set<String> tags = new LinkedHashSet<>();
        final EnumSet<Prompt> answered = EnumSet.noneOf(Prompt.class);
        String emergency, urgent, last = "";
        boolean other, cat, dog, catProduct, dogProduct, unsafe, med;
        boolean well, stable, recent, mild, marked, noItch;
        boolean openMouth;

        Intake(String species) {
            cat = "cat".equals(species);
            dog = "dog".equals(species);
            this.species = cat || dog ? species : "unknown";
        }

        boolean has(Sign sign) { return tags.contains(sign.key); }

        String detail() {
            int count = 0;
            StringBuilder out = new StringBuilder();
            for (Sign s : Sign.values()) {
                if (!has(s) || s == Sign.EAR || s == Sign.PAW) continue;
                if (count++ > 0) out.append('、');
                out.append(s.label);
                if (count == 2) break;
            }
            if (out.length() == 0) return "";
            if (has(Sign.EAR)) out.insert(0, "耳部");
            else if (has(Sign.PAW)) out.insert(0, "爪部");
            return out.toString();
        }

        Prompt next() {
            if (emergency != null || urgent != null || other) return Prompt.NONE;
            if (unsafe && !answered.contains(Prompt.EXPOSURE)) return Prompt.EXPOSURE;
            if ("unknown".equals(species) && !answered.contains(Prompt.SPECIES)) return Prompt.SPECIES;
            if (detail().isEmpty()) return answered.contains(Prompt.SYMPTOM) ? Prompt.NONE : Prompt.SYMPTOM;
            if (!answered.contains(Prompt.WELLNESS)) return Prompt.WELLNESS;
            if (!answered.contains(Prompt.PROGRESS)) return Prompt.PROGRESS;
            if (!answered.contains(Prompt.DURATION)) return Prompt.DURATION;
            if (!answered.contains(Prompt.ITCH)) return Prompt.ITCH;
            if ((has(Sign.ITCH) || has(Sign.PARASITE)) && !answered.contains(Prompt.PARASITE)) return Prompt.PARASITE;
            return Prompt.NONE;
        }

        void medication(String text, String[] parts, Prompt focus) {
            boolean cross = dogProduct && cat || catProduct && dog;
            unsafe |= cross || hit(RISKY, text);
            med |= unsafe || hit(MED, text);
            if (!unsafe) return;
            boolean exposed = focus == Prompt.EXPOSURE && (hit(YES, text) || hit(SKIP, text));
            for (String part : parts) {
                if (part.isEmpty()) continue;
                if (hit(DENY_EXPOSURE, part)) answered.add(Prompt.EXPOSURE);
                if (positive(part, EXPOSED) || !hit(PLAN, part) && positive(part, RISK_BARE)) exposed = true;
            }
            if (exposed) emergency = "可能接触了不适用的药物";
            if (focus == Prompt.EXPOSURE && hit(NO, text)) answered.add(Prompt.EXPOSURE);
        }

        void take(String raw) {
            String text = SPACE.matcher(Normalizer.normalize(raw, Normalizer.Form.NFKC)).replaceAll("");
            // Normalize frequent Mandarin ASR homophones before the existing negation and urgency checks.
            text = text.replace("呼习困","呼吸困").replace("呼吸困南","呼吸困难").replace("呼吸困男","呼吸困难");
            text = FINAL_PUNCT.matcher(text).replaceFirst("");
            if (text.isEmpty()) return;
            last = text;
            Prompt focus = next();
            if (focus != Prompt.NONE && hit(SKIP, text)) answered.add(focus);
            boolean mentionsCat = text.contains("猫");
            boolean mentionsDog = text.contains("狗") || text.contains("犬");
            cat |= mentionsCat;
            dog |= mentionsDog;
            boolean productCat = hit(CAT_PRODUCT, text), productDog = hit(DOG_PRODUCT, text);
            catProduct |= productCat;
            dogProduct |= productDog;
            if ("unknown".equals(species)) {
                other |= hit(OTHER_PET, text);
                if (mentionsCat != mentionsDog && !(productCat || productDog)) species = mentionsCat ? "cat" : "dog";
            }
            String[] parts = CLAUSE.split(text);
            medication(text, parts, focus);
            if (emergency != null) return;
            for (String part : parts) {
                if (part.isEmpty()) continue;
                for (Danger danger : Danger.values()) {
                    if (positive(part, danger.match)) {
                        emergency = danger.reason;
                        return;
                    }
                }
                openMouth |= positive(part, CAT_BREATH);
                if (openMouth && !"dog".equals(species)) {
                    emergency = "张口呼吸需警惕呼吸异常";
                    return;
                }
                for (Sign sign : Sign.values()) {
                    if (!hit(sign.match, part)) continue;
                    if (sign == Sign.ITCH) {
                        answered.add(Prompt.ITCH);
                        if (hit(UNCERTAIN_ITCH, part)) {
                            noItch = false;
                            continue;
                        }
                        if (hit(NO_ITCH, part) && !positive(part, sign.match)) {
                            noItch = true;
                            tags.remove(sign.key);
                        }
                    }
                    if (positive(part, sign.match)) {
                        if (sign == Sign.ITCH) noItch = false;
                        tags.add(sign.key);
                    }
                }
                if (positive(part, UNWELL)) urgent = "精神、食欲或全身状态有变化";
                else if (urgent == null && positive(part, WORSE)) urgent = "局部症状加重或有明显不适";
                if (positive(part, WELL)) {
                    answered.add(Prompt.WELLNESS);
                    well |= hit(BOTH, part);
                }
                if (hit(STABLE, part)) {
                    stable = true;
                    answered.add(Prompt.PROGRESS);
                }
                if (hit(DEWORM, part)) answered.add(Prompt.PARASITE);
                else if (hit(PERIOD, part) && !hit(NOT_ONSET, part)) {
                    if (focus == Prompt.PARASITE) answered.add(Prompt.PARASITE);
                    else {
                        recent = (!answered.contains(Prompt.DURATION) || recent)
                            && hit(RECENT, part) && !hit(LONG, part);
                        answered.add(Prompt.DURATION);
                    }
                }
                if (hit(MILD, part) && (has(Sign.RED) || has(Sign.FLAKES))) mild = true;
                marked |= hit(MARKED, part);
            }
            if (has(Sign.WOUND)) urgent = "可能有皮肤破损";
            else if (has(Sign.WET)) urgent = "可能有渗出、脓液或异味";
            switch (focus) {
                case WELLNESS:
                    if (hit(OK, text) || hit(YES, text) || hit(NO_CHANGE, text)) {
                        well = true;
                        answered.add(focus);
                    }
                    if (hit(POOR, text) || hit(NO, text)) urgent = "精神或食欲有变化";
                    break;
                case PROGRESS:
                    if (hit(YES, text)) urgent = "患处可能在扩大或加重";
                    if (hit(NO, text) || hit(NO_CHANGE, text)) {
                        stable = true;
                        answered.add(focus);
                    }
                    break;
                case ITCH:
                    if (hit(NO, text) || hit(YES, text) || hit(OFTEN, text)) {
                        answered.add(focus);
                        noItch = hit(NO, text);
                        if (!noItch) tags.add(Sign.ITCH.key);
                    }
                    break;
                case PARASITE:
                    if (hit(NO, text) || hit(YES, text)) answered.add(focus);
                    break;
                default:
                    break;
            }
        }

        boolean mildAndStable() {
            return !"unknown".equals(species) && !med && well && stable && recent && mild && noItch
                && !marked && !tags.isEmpty() && tags.size() ==
                   ((has(Sign.FLAKES) ? 1 : 0) + (has(Sign.RED) ? 1 : 0));
        }

        boolean fungalConcern() { return has(Sign.RING) || has(Sign.LOSS) && has(Sign.FLAKES); }

        String precaution() {
            if (unsafe) return "不要自行给它用人药或其他宠物的药。若已接触，立即联系宠物急诊。";
            if (has(Sign.EAR)) return "留意甩头、分泌物和气味。不要把棉签伸进耳道或自行滴药。";
            if (has(Sign.LUMP)) return "记录位置和大小，避免挤压、挑破或自行涂药。";
            if (has(Sign.PAW)) return "若它愿意，看看趾间有无异物或破损。避免反复舔咬，先别涂药。";
            if (fungalConcern()) return "接触后洗手，梳子和垫子分开用。先别自行用药。";
            if (has(Sign.ITCH) || has(Sign.WOUND) || has(Sign.WET))
                return "尽量防止舔咬或抓伤患处，先别涂药。带上用过的药品包装。";
            if (med) return "请兽医核对物种、年龄、体重和用药史，再决定用药。";
            return "记录范围和变化，可在相同光线下拍照对比。先别自行试药。";
        }

        String cause() {
            if (has(Sign.LUMP)) return "肿块的性质需要兽医面诊检查。";
            if (has(Sign.EAR)) return "耳螨和耳道炎症等表现可能相似，建议检查耳道。";
            if (fungalConcern()) return "建议请兽医排查皮肤癣菌等原因，单凭外观不能确诊。";
            if (has(Sign.ITCH) || has(Sign.PARASITE)) return "建议排查寄生虫、过敏等原因，需结合皮肤检查。";
            if (has(Sign.LOSS)) return "可请兽医排查真菌、寄生虫等原因。";
            return "刺激、过敏和感染可能表现相似，需检查皮肤才能区分。";
        }

        Result report() {
            if (emergency != null) {
                return new Result(3, "立即急诊", emergency + "。请立即前往最近的宠物急诊，不要等拍照或分析。",
                    "请同行者联系急诊。若涉及药物，带上包装并说明接触时间。不要自行催吐或喂药。", "", tags);
            }
            if (other) {
                return new Result(2, "请联系异宠门诊", "目前只支持猫和狗，请找能接诊该物种的兽医。",
                    "不要套用犬猫的药物或护理方法。", "", tags);
            }
            if (urgent != null) {
                return new Result(2, "建议今天就诊", urgent + "。请今天联系宠物医院，说明开始时间和变化速度。",
                    precaution(), "", tags);
            }
            Prompt focus = next();
            boolean watch = mildAndStable();
            boolean complete = focus == Prompt.NONE;
            String detail = detail();
            int level = watch ? 1 : complete || has(Sign.LUMP) ? 2 : 0;
            String title = watch ? "短期观察" : level == 2 ? "建议预约检查" : "还需补充信息";
            String summary;
            if (unsafe) summary = "请保留原包装，让兽医核对适用物种、成分和浓度。";
            else if (hit(MED, last)) summary = "先别自行试药。外观相似的皮肤问题，用药可能不同。";
            else if (hit(SPREAD, last)) summary = fungalConcern()
                ? "皮肤癣菌可传给人和其他宠物，目前还不能确定是否感染。"
                : "暂时不能判断是否传染。接触后洗手，清洁用品分开用。";
            else if (watch) summary = "症状轻且范围稳定，今天再看一次。若未缓解请预约，扩大、疼痛或渗液时当天就诊。";
            else if (detail.isEmpty()) summary = complete
                ? "线索还不够，无法排除风险。建议预约兽医检查。" : "可以只描述症状，也可以补一张清晰的近照。";
            else if (hit(WHEN, last)) summary = "建议尽早预约。若扩大、疼痛、渗液或食欲变差，今天就去。";
            else if (hit(HOW, last)) summary = "先记录患处的变化，留意它是否反复舔抓。";
            else if (hit(CAUSE, last) || has(Sign.LUMP)) summary = cause();
            else summary = "你提到了" + detail + "。" + (complete ? "建议预约皮肤检查。" : cause());
            return new Result(level, title, summary, precaution(), focus.text, tags);
        }
    }

    /** 0 = more history needed, 1 = observe briefly, 2 = seek care, 3 = emergency. */
    public static Result assess(String species, String text) {
        Intake intake = new Intake(species);
        if (text != null) {
            for (String raw : text.split("[\\n\\r]+")) {
                intake.take(raw);
                if (intake.emergency != null) break; // Never downgrade an emergency in this session.
            }
        }
        return intake.report();
    }

    /** Thumbnail-only exposure and detail heuristics. No illness or subject recognition. */
    public static String photo(int[] pixels, int width, int height) {
        if (pixels == null || width < 8 || height < 8 || (long) width * height > pixels.length)
            return "画面太小或无法读取，请重新拍一张清晰近照。";
        long total = 0, dark = 0, clipped = 0, edges = 0, differences = 0;
        int[] previousRow = new int[width];
        for (int y = 0, i = 0; y < height; y++) {
            int left = -1;
            for (int x = 0; x < width; x++, i++) {
                int argb = pixels[i];
                if ((argb >>> 24) < 128) {
                    previousRow[x] = left = -1;
                    continue;
                }
                int luma = (77 * ((argb >>> 16) & 255) + 150 * ((argb >>> 8) & 255)
                    + 29 * (argb & 255)) >>> 8;
                if (luma < 38) dark++;
                if (luma > 236) clipped++;
                total++;
                if (left >= 0) {
                    edges += Math.abs(luma - left);
                    differences++;
                }
                if (y > 0 && previousRow[x] >= 0) {
                    edges += Math.abs(luma - previousRow[x]);
                    differences++;
                }
                previousRow[x] = left = luma;
            }
        }
        if (total * 2 < (long) width * height || differences == 0)
            return "可见区域太小，请让患处占据画面中央。";
        if (dark * 5 >= total * 3) return "画面偏暗，请在明亮的散射光下重拍，避免阴影。";
        if (clipped * 5 >= total * 3) return "高光过多，试试关闭闪光灯，避开反光再拍。";
        if (edges < differences * 4) return "细节较少，请对焦皮肤，稳住手机再拍。";
        return "画面有可见细节。这里只检查亮度和细节，无法据此判断病因。";
    }
}
