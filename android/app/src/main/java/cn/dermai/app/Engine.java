package cn.dermai.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

/** Offline inference only. No sockets, URLs, credentials or server process. */
final class Engine {
    static final String MODEL="Qwen3.5 · 0.8B";
    static final String TEXT_HASH="bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517";
    static final String IMAGE_HASH="56e4c6cfe73b0c82e3e82bc518d7591997e61d81f723fc41a586f4fa69ea2453";
    static final String[] CUES={"局部发红","毛发稀疏","皮屑或结痂","皮肤破损"};
    private static final String END="<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    private static volatile long lastMillis;
    private static final Object LOCK=new Object();
    static JSONObject obj(Object... pairs){
        try{JSONObject data=new JSONObject();for(int i=0;i<pairs.length;i+=2)data.put((String)pairs[i],pairs[i+1]);return data;}
        catch(JSONException ex){throw new IllegalArgumentException(ex);}
    }
    private static String hex(byte[] raw){
        StringBuilder b=new StringBuilder();for(byte v:raw)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();
    }
    private static File weight(Context c,String sha){return new File(c.getNoBackupFilesDir(),"qwen-"+sha.substring(0,10)+".gguf");}
    static boolean ready(Context c){return weight(c,TEXT_HASH).length()==532517120L&&weight(c,IMAGE_HASH).length()==204987232L;}
    static String speed(){long ms=lastMillis;return ms>0?String.format(Locale.CHINA,"上次用时 %.1f 秒",ms/1000f):"本机推理";}
    private static String install(Context c,String asset,String hash,long length)throws Exception{
        File target=weight(c,hash);
        if(target.length()==length)return target.getAbsolutePath();
        File temp=new File(target.getPath()+".part");
        if(target.getParentFile().getUsableSpace()+temp.length()<length+20_000_000L)
            throw new IOException("STORAGE");
        MessageDigest check=MessageDigest.getInstance("SHA-256");
        try{
            try(InputStream input=c.getAssets().open(asset); FileOutputStream out=new FileOutputStream(temp)){
                byte[] buf=new byte[256*1024];int count;
                while((count=input.read(buf))!=-1){
                    check.update(buf,0,count);out.write(buf,0,count);
                }
                out.getFD().sync();
            }
            if(temp.length()!=length||!hex(check.digest()).equals(hash)||!temp.renameTo(target))throw new IOException("MODEL");
        } finally {if(temp.exists())temp.delete();}
        return target.getAbsolutePath();
    }
    private static String model(Context c)throws Exception{return install(c,"qwen35.gguf",TEXT_HASH,532517120L);}
    private static String projector(Context c)throws Exception{return install(c,"eye.gguf",IMAGE_HASH,204987232L);}
    static void release(){synchronized(LOCK){try{NativeLlm.unload();}catch(LinkageError ignore){}}}
    private static String prompt(String instruction,String input){
        return "<|im_start|>system\n"+instruction+"<|im_end|>\n<|im_start|>user\n"+input+END;
    }
    private static String clean(String text){
        if(text==null)return "";
        return text.replaceAll("(?s)<think>.*?</think>","").replace("<|im_end|>","").replaceAll("[\\r\\n\\t]+"," ").trim();
    }
    private static final Pattern HAZARD=Pattern.compile("诊断|确诊|感染|治疗|用药|处方|药膏|抗生素|口服|外用|消毒|激素|涂抹|喷洒|剂量|滴剂|喂食|无需|不用|没事|无害|放心|建议|立即|应该|请|必须|过敏|细菌|真菌|寄生虫|湿疹|皮炎|瘙痒症|中毒|癣|病因|医生|系统|助手|指令|[A-Za-z<>#%]|毫克|毫升|每公斤");
    // Summaries must not introduce unsupported clinical observations. Only owner messages drive Triage.
    static String summary(Context c,String species,String raw)throws Exception{
        String text=raw.replaceAll("[<>|\\p{Cntrl}]"," ").trim();
        if(text.length()>260)text=text.substring(text.length()-260);
        String animal=species.equals("cat")?"猫咪":species.equals("dog")?"狗狗":"宠物";
        String p=prompt("你是知爪。把主人描述的"+animal+"情况用一句中文复述，保留时间、部位和症状。不诊断，不给建议，不编造。",text);
        String record;
        synchronized(LOCK){
            String path=model(c);long start=SystemClock.elapsedRealtime();
            record=clean(NativeLlm.generate(path,p,58));
            lastMillis=SystemClock.elapsedRealtime()-start;
        }
        if(record.isEmpty())throw new IOException("EMPTY");
        if(record.length()>85||HAZARD.matcher(record).find()||record.contains("？")||record.contains("?"))return "";
        Triage.Result source=Triage.assess(species,raw),out=Triage.assess(species,record);
        Set<String> confirmed=new HashSet<>(Arrays.asList(source.tags));
        if(out.level>source.level||!confirmed.containsAll(Arrays.asList(out.tags))||out.tags.length==0)return "";
        if(record.contains("左")&&!raw.contains("左")||record.contains("右")&&!raw.contains("右"))return "";
        return record;
    }
    static String photo(Context c,Bitmap image)throws Exception{
        int w=image.getWidth(),h=image.getHeight(),side=Math.min(w,h);
        Bitmap scaled=Bitmap.createScaledBitmap(Bitmap.createBitmap(image,(w-side)/2,(h-side)/2,side,side),256,256,true);
        int[] colors=new int[256*256];scaled.getPixels(colors,0,256,0,0,256,256);
        byte[] rgb=new byte[colors.length*3];int k=0;
        for(int v:colors){rgb[k++]=(byte)(v>>16);rgb[k++]=(byte)(v>>8);rgb[k++]=(byte)v;}
        String p=prompt("只描述实际可见的犬猫皮肤特征，不诊断。","<__media__>\n选择画面最明显的一种外观，只答一个选项：局部发红、毛发稀疏、皮屑或结痂、皮肤破损、无法判断。");
        String out;
        synchronized(LOCK){
            String m=model(c),eye=projector(c);
            long start=SystemClock.elapsedRealtime();
            out=clean(NativeLlm.describe(m,eye,p,rgb,256,256,20));
            lastMillis=SystemClock.elapsedRealtime()-start;
        }
        if(out.isEmpty())throw new IOException("EMPTY");
        for(String cue:CUES)if(out.equals(cue)||out.equals(cue+"。"))return cue;
        return "";
    }
    static String cue(String clip){
        for(String item:CUES)if(clip.contains("与「"+item+"」外观相似"))return item;
        return "";
    }
    static String combine(String clip,String result){
        String local=cue(clip);
        if(!local.isEmpty()&&local.equals(result))
            return "Qwen3.5 + CLIP · 双模型看图\n画面与「"+local+"」外观相似。请对照实际情况，无法凭照片确定病因。";
        if(!local.isEmpty()&&!result.isEmpty())
            return "Qwen3.5 + CLIP · 结果不一致\n两个模型看到了不同线索。建议换个角度补拍，并描述患处。";
        if(local.isEmpty()&&result.isEmpty())
            return "Qwen3.5 + CLIP · 本机看图\n没有能可靠区分的皮肤线索。请拨开被毛，对焦患处后再拍。";
        return "Qwen3.5 + CLIP · 需要核对\n仅一个模型提示与「"+(local.isEmpty()?result:local)+"」外观相似。请仔细核对，不能据此诊断。";
    }
    static String unavailable(Throwable e){
        return "STORAGE".equals(e.getMessage())?"空间不足，请腾出 1 GB 后重试。":"模型未能完成推理，可在设置中运行离线自检。";
    }
}
