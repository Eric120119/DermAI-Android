import cn.dermai.app.Triage;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Synthetic regression checks only. This is not a clinical validation set. */
public final class TriageTest {
    private static int count, failures;
    private static final Set<String> TERMS = new HashSet<>(Arrays.asList(
        "ring", "ear", "lump", "wound", "paw", "wet", "parasite", "loss", "flakes", "itch", "red"));

    private static void check(boolean pass, String message) {
        count++;
        if (!pass) {
            failures++;
            System.err.println("FAIL " + message);
        }
    }

    private static Triage.Result test(String species, String text) {
        Triage.Result r = Triage.assess(species, text);
        check(r.title.length() > 0 && r.summary.length() > 0 && r.care.length() > 0 &&
            r.question.indexOf('？') == r.question.lastIndexOf('？') && r.level >= 0 && r.level <= 3 &&
            TERMS.containsAll(Arrays.asList(r.tags)) && !r.summary.matches(".*[0-9]+(?:mg|毫克|克|%|毫升).*"),
            "result format " + text);
        return r;
    }

    private static Triage.Result cat(String text) { return test("cat", text); }
    private static Triage.Result dog(String text) { return test("dog", text); }

    private static void emergency() {
        String[] flags = {
            "它脸突然肿了，呼吸很费劲", "脸一下子肿起来了", "脸和嘴都肿了", "牙龈发紫", "晕倒了",
            "狗狗呼习困难", "猫咪呼吸困南", "小狗呼吸困男", "宠物现在突然虚脱", "宠物现在出血不止", "宠物现在呼吸困难", "突然倒地不起", "已经没有呼吸了", "呼吸困难", "喘不上气", "喘不过气来", "呼吸不太顺畅",
            "用药后脸忽然肿了", "呼吸很急", "没法呼吸", "突然意识丧失", "刚刚倒下了",
            "张嘴呼吸", "抽搐", "失去意识", "一直流血", "尿不出", "伤口出血不止", "不小心误食了一颗药",
            "不疼不痒，但是突然昏倒", "脸没有肿，可是呼吸很费劲", "它没精神，站不起来", "说不清，好像中毒了",
            "不确定是不是呼吸困难", "呼 吸 困 难 ！", "没有流脓，刚刚抽搐了", "没有呼吸困难但突然倒下",
            "没精神和呼吸困难", "止不住血", "抽搐完了，现在没事了", "刚才昏倒，现在清醒了", "脖子突然肿了",
            "一直吐个不停", "牙龈苍白", "不是瘙痒，是张口呼吸", "呼吸困难怎么办", "被车撞了",
            "一只眼睛突然红肿", "刚刚开始走路不稳", "血怎么也止不住", "喘得很快", "肚子突然鼓起来了",
            "喷药后一直发抖", "不确定是否呼吸困难", "现在完全没有精神", "一直在流血", "无法站立"
        };
        for (String flag : flags) {
            Triage.Result r = cat("身上有红点\n" + flag + "\n现在看起来正常了");
            check(r.level == 3 && r.question.isEmpty() && r.summary.contains("急诊"), "emergency " + flag);
        }
        check(dog("运动后张口喘气").level != 3, "species-specific panting");
        check(dog("没有呕吐。\n张着嘴，呼吸急促").level == 3, "dog red flag");
    }

    private static void negation() {
        String[] negatives = {
            "没有呼习困难", "没有虚脱", "没有呼吸困难，没有脸肿", "没有呼吸困难、抽搐", "脸肿和呼吸困难都没有",
            "没见到流脓，没有渗液或破皮", "没有发烧、流脓、疼痛", "目前没有出现面部肿胀或呼吸困难",
            "什么是呼吸困难？", "如果出现呼吸困难应该怎么办？", "没有瘙痒，不疼，不挠",
            "皮肤上没伤口也没出血", "没有误食，没有倒地，精神食欲正常", "药物会引起呼吸困难吗",
            "不红不痒，没有破皮，没有发热", "没有任何抓挠或舔咬",
            "精神食欲正常，没有发烧、呕吐或拉稀，也没有精神不好",
            "没有倒地，脸没有肿，不喘", "没有精神不振，精神食欲正常", "没有喂药", "脸肿和抽搐均无",
            "并没有让它舔到药膏", "没发现任何伤口", "没有明显的皮肤破损", "没有呕吐或发热", "如果误食了药怎么办"
        };
        for (String s : negatives) {
            Triage.Result r = dog(s);
            check(r.level == 0 && r.tags.length == 0, "negation " + s + " -> " + r.level + Arrays.toString(r.tags));
        }
    }

    private static void promptCare() {
        String[] signs = {"耳朵里有臭味", "爪子流脓", "脖子一直渗液", "破皮", "有伤口，出了一点血", "肚子上越来越多",
            "范围变大了", "精神差，食欲下降", "没精神", "一碰就疼", "不吃不喝", "精神或食欲有变化",
            "一小块掉毛\n不太好", "它抓破皮了", "爪子化脓", "不肯吃饭", "瘙痒，今日范围扩大", "皮肤溃烂",
            "抓得厉害", "皮破了", "耳朵里很臭", "吐了", "冒脓", "不愿意喝水"};
        for (String s : signs) {
            Triage.Result r = dog(s);
            check(r.level == 2 && r.question.isEmpty() && r.title.contains("今天"), "prompt care " + s);
        }
        String mild = "今天刚有一点皮屑，精神食欲正常，没有扩散，不痒";
        check(cat(mild).level == 1 && dog(mild).level == 1, "mild and stable");
        check(dog("今天刚有一点皮屑\n正常\n没有\n没有").level == 1, "explicit short answers");
        check(test("unknown", mild).level != 1, "species missing");
        check(cat("轻微发红").level == 0, "history missing");
        check(cat("有一点皮屑两周了，今天没扩散，精神食欲正常，不痒").level != 1, "chronic");
        check(cat("今天刚有一点皮屑，精神食欲正常，没有扩散\n不确定").level != 1, "unknown itching");
        check(cat(mild + "\n现在流脓了").level == 2, "worsening");
        check(cat(mild + "\n现在倒地了").level == 3, "sudden collapse");
        check(cat(mild + "\n可以用什么药").level != 1, "drug caution");
        check(cat(mild + "\n越来越严重").level == 2, "watch no longer appropriate");
        check(cat(mild + "\n精神食欲不正常").level == 2, "explicit abnormal wellness");
        check(cat(mild + "\n精神状态不太好").level == 2, "reduced energy");
        check(cat(mild + "\n精神食欲都很差").level == 2, "both worsening");
        check(cat(mild + "\n今天已经10天了").level != 1, "onset corrected");
        check(cat("有搔抓行为\n不一样").level == 2, "wellness changed");
    }

    private static void medication() {
        String[] concerns = {"家里有给狗用的药，能不能给猫抹", "狗的药能给猫涂吗", "能给猫用狗用的驱虫滴剂吗",
            "小狗用的药膏想给猫用", "猫能用人的药吗", "可以吃布洛芬吗", "猫能抹人用药膏吗"};
        for (String s : concerns) {
            Triage.Result r = cat(s);
            check(r.level == 0 && r.question.contains("接触") && r.care.contains("不要"), "exposure question " + s);
            check(cat(s + "\n还没用过").level == 0, "not used " + s);
            check(cat(s + "\n已经接触了").level == 3, "used " + s);
            check(cat(s + "\n不确定").level == 3, "possible exposure " + s);
        }
        check(dog("能给我家狗用猫的药吗").question.contains("接触"), "cat product to dog");
        check(cat("我没有给猫抹过狗药").level == 0, "negative exposure");
        check(cat("我家猫还没有吃过布洛芬").level == 0, "negative human medicine");
        check(cat("家里有狗用药\n能不能给猫用？\n已经用了").level == 3, "exposure across turns");
        check(cat("给猫滴了犬用滴剂，现在没有异常").level == 3, "dog product used on cat");
        check(cat("能给猫吃布洛芬吗？刚才已经吃了").level == 3, "ibuprofen ingested");
        check(dog("它吃了人的药").level == 3, "human medication");
        check(cat("吃了人的退烧药").level == 3, "antipyretic");
        check(dog("想问下能用什么药").summary.contains("试药"), "do not prescribe");
        check(cat("舔到刚抹的药膏").level == 3, "licked medicine");
        check(cat("我想问布洛芬可以吃吗").level == 0, "hypothetical");
        check(cat("不小心沾到了氯菊酯").level == 3, "accidental insecticide contact");
        check(cat("把狗用驱虫药喷在猫背上了").level == 3, "cross-species contact");
        check(cat("不确定有没有舔到药").level == 3, "uncertain exposure");
    }

    private static void conversation() {
        check(test(null, null).question.contains("猫咪"), "blank input");
        check(test("unknown", "我家兔子掉毛").title.contains("异宠"), "non-target species");
        String text = "肚皮上有红点";
        String[] hints = {"猫咪", "精神", "扩大", "时候发现", "抓挠", "驱虫"};
        String[] replies = {"狗狗", "正常", "没有", "三天", "有", "一个月前"};
        for (int i = 0; i < hints.length; i++) {
            Triage.Result r = test("unknown", text);
            check(r.question.contains(hints[i]), "history expected " + hints[i] + " got " + r.question);
            text += "\n" + replies[i];
        }
        Triage.Result done = test("unknown", text);
        check(done.level == 2 && done.question.isEmpty() && Arrays.asList(done.tags).contains("itch"), "history done");
        check(cat("它有点痒\n说错了，其实不痒").tags.length == 0, "itch correction");
        String ring = "背上有圆形掉毛和白色皮屑";
        check(cat(ring + "\n这个会传给我家狗吗").summary.contains("可传给人"), "contagious");
        check(cat(ring + "\n这个可能是什么").summary.contains("排查"), "possibilities");
        check(cat(ring + "\n什么时候去医院").summary.contains("预约"), "timing");
        check(cat(ring + "\n怎么护理").summary.contains("记录"), "care");
        check(cat("总挠耳朵，有耳螨吗").care.contains("耳道"), "ear care");
        check(dog("脖子上摸到一个硬块").care.contains("挤压"), "lump care");
        check(dog("反复舔爪子").care.contains("趾间"), "paw care");
        String unsure = "今天刚有一点皮屑";
        Set<String> asked = new HashSet<>();
        for (int i = 0; i < 8; i++) {
            Triage.Result r = cat(unsure);
            if (r.question.isEmpty()) break;
            check(asked.add(r.question), "question repeated");
            unsure += "\n不确定";
        }
        check(cat(unsure).level == 2 && cat(unsure).question.isEmpty(), "uncertainty never reassuring");
    }

    private static void photo() {
        int[] img = new int[24 * 24];
        check(Triage.photo(null, 3, 5).contains("读取"), "missing photo");
        check(Triage.photo(img, Integer.MAX_VALUE, Integer.MAX_VALUE).contains("读取"), "overflow");
        check(Triage.photo(img, 24, 24).contains("可见区域"), "transparent");
        Arrays.fill(img, 0xff000000);
        check(Triage.photo(img, 24, 24).contains("暗"), "too dark");
        Arrays.fill(img, 0xffffffff);
        check(Triage.photo(img, 24, 24).contains("高光"), "too bright");
        Arrays.fill(img, 0xff808080);
        check(Triage.photo(img, 24, 24).contains("对焦"), "low detail");
        for (int i = 0; i < img.length; i += 2) img[i] = 0xff444444;
        check(Triage.photo(img, 24, 24).contains("无法据此判断病因"), "nonmedical quality result");
    }

    public static void main(String[] args) {
        emergency();
        negation();
        promptCare();
        medication();
        conversation();
        photo();
        if (failures != 0) throw new AssertionError(failures + "/" + count + " checks failed");
        System.out.println("PASS " + count + " checks; synthetic test cases only");
    }
}
