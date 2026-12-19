package cn.dermai.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import org.json.*;
import static cn.dermai.app.Engine.obj;

public final class MainActivity extends Ui {
    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService workers=Executors.newFixedThreadPool(4);
    Vault vault;boolean readOnly,clearing;
    int pendingPhotos;
    static final int DRAFT_LIMIT=800, MAX_PHOTOS_IN_FLIGHT=2;
    JSONArray visits=new JSONArray(),pets=new JSONArray();JSONObject visit;
    String pet="",species="unknown",draft="";
    int tab=0,epoch=0;
    FrameLayout stage;LinearLayout base,stream,nav,composer,welcome;
    ScrollView timeline; EditText editor;
    Bitmap attached;
    final LinkedHashMap<JSONObject,Bitmap> thumbnails=new LinkedHashMap<>();
    final ExecutorService local=Executors.newSingleThreadExecutor();
    boolean checking;
    String diagnostics="";
    boolean wide(){return width()>=760&&getResources().getConfiguration().screenHeightDp>=435;}
    CameraRoom room;
    Talk talk;
    boolean resumed,keyboard,locating;
    long lastSend=-1000;
    Runnable granted;
    LocationListener locator;
    static final int IMAGE=20,PERMISSION=21;
    static final int[] navIcons={R.drawable.i_message_circle_more,R.drawable.i_hospital,R.drawable.i_notebook_text,R.drawable.i_settings};
    static final String[] tabs={"问诊","附近医院","档案","设置"};
    static final String[] labels={"频繁抓挠","局部掉毛","皮肤发红","皮屑结痂"};
    static final int[] symbols={R.drawable.i_hand,R.drawable.i_feather,R.drawable.i_sun,R.drawable.i_droplets};
    static final int[] shades={0xff336aff,0xff8057dd,0xffde6646,0xff009a9e};
    int width(){return getResources().getConfiguration().screenWidthDp;}
    static void set(JSONObject j,String k,Object v){try{j.put(k,v);}catch(Exception e){throw new IllegalArgumentException(e);}}
    void save(){
        if(readOnly||clearing)return;
        vault.save(obj("visits",visits,"pets",pets,"pet",pet,"species",species),()->main.post(()->toast("本机加密保存失败，请检查剩余空间")));
    }
    JSONArray turns(){return visit.optJSONArray("turns");}
    boolean empty(){return turns().length()==0;}
    String petTitle(){return !pet.isEmpty()?pet:species.equals("cat")?"猫咪":species.equals("dog")?"狗狗":"选择宠物";}
    int petIcon(){return species.equals("cat")?R.drawable.i_cat:species.equals("dog")?R.drawable.i_dog:R.drawable.i_paw_print;}
    void fresh(){
        if(pet.isEmpty())species="unknown";
        visit=obj("pet",pet,"species",species,"turns",new JSONArray());epoch++;draft="";attached=null;thumbnails.clear();
    }
    @Override public void onCreate(Bundle bundle){
        super.onCreate(bundle);
        Window w=getWindow();w.setStatusBarColor(Color.TRANSPARENT);w.setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=30)w.setDecorFitsSystemWindows(false);
        else w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        w.getDecorView();
        if(Build.VERSION.SDK_INT>=30&&w.getInsetsController()!=null)w.getInsetsController().setSystemBarsAppearance(WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        stage=new FrameLayout(this);stage.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xfff7fbff,0xffeaf4ff,0xfff9fbff,WHITE}));
        stage.setOnApplyWindowInsetsListener((v,in)->{
            int b=in.getSystemWindowInsetBottom(),t=in.getSystemWindowInsetTop(),l=in.getSystemWindowInsetLeft(),r=in.getSystemWindowInsetRight();
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets i=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                b=i.bottom;t=i.top;l=i.left;r=i.right;
            }
            keyboard=b>dp(98);
            v.setPadding(l,t,r,b);
            if(nav!=null)nav.setVisibility(keyboard?View.GONE:View.VISIBLE);
            if(timeline!=null&&empty())keyboardHome();
            if(keyboard&&timeline!=null&&!empty())bottom();
            return in;
        });
        setContentView(stage);
        vault=new Vault(this);
        try{
            JSONObject v=vault.load();if(v.has("visits"))visits=v.getJSONArray("visits");if(v.has("pets"))pets=v.getJSONArray("pets");
            for(int i=0;i<visits.length();i++){JSONArray a=visits.getJSONObject(i).getJSONArray("turns");for(int j=0;j<a.length();j++)if(a.getJSONObject(j).remove("working")!=null)set(a.getJSONObject(j),"hint","上次分析已中断，请重新提交。");}
            pet=v.optString("pet");species=v.optString("species","unknown");
        }catch(Exception e){readOnly=true;toast("无法解密档案，本次仅在内存中使用，原文件保持不变");}
        talk=new Talk(this);
        fresh();show(0);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration c){
        super.onConfigurationChanged(c);
        if(room==null){show(tab);return;}
        // Keep the same conversation and controls, reopen the lens for its new orientation.
        CameraRoom current=room;
        current.pausePreview();
        stage.post(()->{if(resumed && room==current)current.resumePreview();});
    }
    @Override protected void onResume(){super.onResume();resumed=true;if(room!=null)room.resumePreview();if(afterResume!=null){Runnable again=afterResume;afterResume=null;again.run();}}
    @Override protected void onPause(){
        resumed=false;if(room!=null){if(granted==null)room.end();else room.pausePreview();}if(talk!=null)talk.stop();stopLocation();super.onPause();
    }
    @Override protected void onDestroy(){
        if(room!=null)room.close();if(talk!=null)talk.destroy();workers.shutdownNow();local.shutdownNow();super.onDestroy();
    }
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(level>=TRIM_MEMORY_UI_HIDDEN&&!local.isShutdown())local.execute(()->{Engine.release();Speech.release();Vision.release();});}
    @Override public void onBackPressed(){
        if(room!=null){room.end();return;}
        if(tab!=0){show(0);return;}
        if(attached!=null){attached=null;show(0);return;}
        if(!empty()){fresh();show(0);return;}
        super.onBackPressed();
    }
    void show(int index){
        hideKeys();stopLocation();tab=index;editor=null;timeline=null;stream=null;
        stage.removeAllViews();base=col();base.setFocusableInTouchMode(true);base.requestFocus();
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(wide()?Math.min(dp(1100),getResources().getDisplayMetrics().widthPixels):width()>640?dp(608):F,F,Gravity.CENTER_HORIZONTAL);stage.addView(base,lp);
        if(index==0)chat();
        else {
            LinearLayout b=col();b.setPadding(dp(20),dp(24),dp(20),dp(30));
            put(b,label(index==2?"健康档案":tabs[index],28,NAVY,true),0);
            if(index==1)hospital(b);else if(index==2)history(b);else settings(b);
            int gutter=wide()?Math.max(0,(Math.min(1100,width())-680)/2):0;
            add(base,scroll(b),F,0,1,gutter,0,gutter,0);
        }
        nav=row();nav.setBackgroundColor(0xf9ffffff);nav.setElevation(dp(3));nav.setGravity(C);pad(nav,10,4);
        for(int i=0;i<4;i++){
            final int dest=i;int color=i==index?BLUE:MUTED;
            LinearLayout n=col();n.setGravity(C);n.setSelected(i==index);
            ImageView ic=add(n,icon(navIcons[i],color,22),46,30);pad(ic,0,3);if(i==index)ic.setBackground(round(ICE,15,0));
            add(n,centered(tabs[i],12,color,i==index),W,W,0,0,2,0,0);
            add(nav,tap(n,()->{if(dest!=tab)show(dest);}),0,56,1,0,0,0,0);
        }
        add(base,nav,F,W);if(keyboard)nav.setVisibility(View.GONE);stage.requestApplyInsets();
    }
    void chat(){
        LinearLayout bar=add(base,row(),F,62,0,18,1,10,0);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_app);add(bar,logo,34,34);
        gap(bar,8);TextView word=add(bar,label("DermAI",22,NAVY,true),W,W);word.setLetterSpacing(-.035f);
        grow(bar);
        LinearLayout chip=row();chip.setGravity(C);pad(chip,11,0);chip.setBackground(round(WHITE,22,LINE));
        add(chip,icon(petIcon(),BLUE,19),19,19);gap(chip,6);
        TextView choice=add(chip,label(petTitle(),14,NAVY,true),W,W);choice.setMaxWidth(dp(width()<370?58:86));choice.setSingleLine();choice.setEllipsize(TextUtils.TruncateAt.END);
        gap(chip,4);add(chip,icon(R.drawable.i_chevron_down,MUTED,15),15,15);
        add(bar,tap(chip,this::choosePet),W,40);gap(bar,4);
        add(bar,btn(R.drawable.i_pen_line,"新建问诊",NAVY,44,22,()->{fresh();show(0);toast("已开启新问诊");}),44,44);
        if(wide()){
            LinearLayout split=add(base,row(),F,0,1,15,0,15,0);
            split.setClipChildren(false);
            if(empty()){
                LinearLayout hero=col();hero.setGravity(C);
                int h=getResources().getConfiguration().screenHeightDp;
                add(hero,new Orb(this),F,Math.max(144,Math.min(285,h-351)));
                put(hero,centered("今天，毛孩子怎么了？",26,NAVY,true),7);
                put(hero,centered("拍张患处照片，或说说它的皮肤状况",15,MUTED,false),10);
                add(split,scroll(hero),0,F,1,0,0,6,0);
            }else{
                stream=col();timeline=scroll(stream);add(split,timeline,0,F,1.10f,0,0,2,0);conversation();
            }
            LinearLayout panel=col();panel.setGravity(CV);panel.setClipChildren(false);
            LinearLayout head=add(panel,row(),F,W,0,20,13,20,1);
            add(head,label(empty()?"常见症状":"补充症状",18,NAVY,true),W,W);grow(head);
            add(head,icon(R.drawable.i_shield_check,TEAL,16),16,16);gap(head,5);
            add(head,label("本机 AI · 离线可用",13,TEAL,false),W,W);
            symptomGrid(panel,true,false);compose(panel);
            ScrollView right=add(split,scroll(panel),0,F,1,5,0,0,0);
            if(attached!=null)right.post(()->right.fullScroll(View.FOCUS_DOWN));
            if(!empty())bottom();
            return;
        }
        stream=col();timeline=scroll(stream);add(base,timeline,F,0,1,0,0,0,0);
        if(empty()){welcome();keyboardHome();}else conversation();
        compose(base);
        if(!empty())bottom();
    }
    void keyboardHome(){
        if(welcome==null||stream.getChildCount()<2)return;
        welcome.setVisibility(keyboard?View.GONE:View.VISIBLE);
        stream.getChildAt(1).setVisibility(keyboard?View.VISIBLE:View.GONE);
    }
    void welcome(){
        stream.setGravity(C);
        welcome=put(stream,col(),0);welcome.setGravity(C);
        LinearLayout compactView=put(stream,col(),0);compactView.setGravity(C);
        if(getResources().getConfiguration().screenHeightDp>660)add(compactView,new Orb(this),F,115);
        put(compactView,centered("可以说说部位、变化和持续时间",14,MUTED,false),5);
        int height=getResources().getConfiguration().screenHeightDp;
        boolean compact=height<775,tiny=height<670;
        add(welcome,new Orb(this),F,tiny?Math.max(58,Math.min(142,height-495)):compact?155:220);
        put(welcome,centered("今天，毛孩子怎么了？",width()<360?23:26,NAVY,true),compact?0:10);
        if(!tiny)put(welcome,centered("拍张患处照片，或说说它的皮肤状况",15,MUTED,false),9);
        symptomGrid(welcome,compact,tiny);
    }
    void symptomGrid(LinearLayout parent,boolean compact,boolean tiny){
        LinearLayout grid=add(parent,col(),F,W,0,20,tiny?12:compact?22:35,20,tiny?5:14);grid.setClipChildren(false);
        for(int j=0;j<2;j++){
            LinearLayout line=put(grid,row(),j*(tiny?7:12));line.setClipChildren(false);
            for(int k=0;k<2;k++){
                int n=j*2+k;LinearLayout chip=row();chip.setGravity(C);card(chip,18);
                add(chip,icon(symbols[n],shades[n],20),21,21);gap(chip,9);
                add(chip,label(labels[n],15,NAVY,false),W,W);tap(chip,()->submit(draft.isEmpty()?labels[n]:draft+"，"+labels[n],attached));
                add(line,chip,0,tiny?42:compact?48:54,1,k*12,0,0,0);
            }
        }
    }
    void compose(LinearLayout host){
        composer=add(host,col(),F,W,0,14,8,14,0);card(composer,26);
        composer.setBackground(round(WHITE,26,0xffbfd8ff));composer.setElevation(dp(7));pad(composer,10,9);
        if(attached!=null){
            LinearLayout preview=put(composer,row(),2);ImageView pic=add(preview,new ImageView(this),56,56);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);pic.setImageBitmap(attached);
            gap(preview,10);add(preview,note("待分析的照片"),W,W);grow(preview);
            add(preview,btn(R.drawable.i_x,"移除照片",MUTED,44,20,()->{attached=null;show(0);}),44,44);
        }
        editor=new EditText(this);editor.setHint(attached==null?"描述症状，或添加患处照片…":"补充说明，或直接发送照片");editor.setHintTextColor(0xff7d91ad);editor.setTextColor(NAVY);
        editor.setTextSize(16);editor.setBackground(null);editor.setMinHeight(dp(43));pad(editor,8,4);
        editor.setMaxLines(3);editor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        // Never truncate a voice transcript when the existing draft is at the typing limit.
        editor.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Math.max(DRAFT_LIMIT,draft.length()))});
        editor.setText(draft);editor.setSelection(editor.length());
        editor.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){draft=s.toString();}public void afterTextChanged(Editable s){}});
        editor.setOnEditorActionListener((v,id,ev)->{if(id==EditorInfo.IME_ACTION_SEND){send();return true;}return false;});
        put(composer,editor,0);
        LinearLayout tools=put(composer,row(),5);
        int size=width()<360?40:46;
        ImageView cam=add(tools,btn(R.drawable.i_camera,"拍照",BLUE,size,22,()->camera(0)),size,size);cam.setBackground(round(ICE,24,0));
        add(tools,btn(R.drawable.i_image,"相册选图",NAVY,size,22,this::gallery),size,size);
        add(tools,btn(R.drawable.i_mic,"语音输入",NAVY,size,22,()->talk.start(false)),size,size);
        grow(tools);
        LinearLayout call=row();call.setGravity(C);call.setBackground(round(ICE,22,0xffd5e4ff));pad(call,width()<360?9:12,0);
        add(call,icon(R.drawable.i_video,BLUE,19),20,20);gap(call,6);add(call,label(width()<360?"视频":"视频问诊",14,BLUE,true),W,W);
        add(tools,tap(call,this::video),W,41);gap(tools,8);
        ImageView go=add(tools,btn(R.drawable.i_arrow_up,"发送",WHITE,44,24,this::send),44,44);go.setBackground(blue(23));
        LinearLayout hint=add(host,row(),F,40);hint.setGravity(C);
        add(hint,icon(R.drawable.i_shield_check,SOFT,14),14,14);gap(hint,5);
        add(hint,label("初筛不能替代兽医诊断",12,MUTED,false),W,W);gap(hint,9);
        add(hint,label("急症自查",12,BLUE,true),W,W);tap(hint,this::urgentGuide);
    }
    void urgentGuide(){
        Sheet sh=new Sheet("需要立即就医吗？");
        put(sh.body,note("如果宠物出现下列情况，请直接联系最近的宠物急诊。点选正在发生的情况可查看紧急提示。"),4);
        for(String sx:new String[]{"呼吸困难","突然虚脱","出血不止"}){
            sh.choice(R.drawable.i_triangle_alert,sx,"",()->submit((draft.isEmpty()?"":draft+"，")+"宠物现在"+sx,null));
        }
        put(sh.body,button("直接找附近医院",true,sh.done(()->show(1))),12);
    }
    void suggestions(LinearLayout card,String q){
        String[] choices=null;
        if(q.contains("猫咪还是狗狗"))choices=new String[]{"猫咪","狗狗"};
        else if(q.contains("精神和食欲"))choices=new String[]{"精神食欲正常","食欲下降"};
        else if(q.contains("有扩大"))choices=new String[]{"没有扩大","范围在扩大"};
        else if(q.contains("最早"))choices=new String[]{"今天发现","两天前","一周前"};
        else if(q.contains("皮肤看上去"))choices=new String[]{"皮肤发红","掉毛","皮屑"};
        else if(q.contains("反复抓挠"))choices=new String[]{"经常抓挠","没有抓挠或舔咬"};
        if(choices==null)return;
        LinearLayout line=put(card,row(),10);
        for(String s:choices){
            TextView v=centered(s,14,BLUE,false);pad(v,3,10);v.setMinHeight(dp(42));v.setBackground(round(WHITE,14,LINE));
            add(line,tap(v,()->{
                if(q.contains("猫咪还是狗狗")){
                    species=s.equals("猫咪")?"cat":"dog";set(visit,"species",species);
                }
                submit(draft.isEmpty()?s:s+"，"+draft,attached);
            }),0,W,1,line.getChildCount()==0?0:9,0,0,0);
        }
    }
    void bottom(){ScrollView target=timeline;if(target!=null)target.post(()->target.scrollTo(0,target.getChildAt(0).getHeight()));}
    void send(){
        long now=SystemClock.elapsedRealtime();
        if(now-lastSend<450&&draft.trim().isEmpty()&&attached==null)return;
        lastSend=now;submit(draft.trim(),attached);
    }
    String ownerText(){
        StringBuilder b=new StringBuilder();for(int i=0;i<turns().length();i++){
            String t=turns().optJSONObject(i).optString("text");if(!t.isEmpty())b.append(t).append('\n');
        }return b.toString();
    }
    void submit(String text,Bitmap pic){
        if(text.isEmpty()&&pic==null){toast("请先描述症状或添加照片");return;}
        if(turns().length()>=60){
            if(emergency()){show(1);return;}
            if(Triage.assess(species,ownerText()+text).level<3){
                confirm("当前记录已有 60 轮","已有问诊会保存在档案中。是否从这条消息开始新问诊？","开始",()->{fresh();submit(text,pic);});return;
            }
        }
        if(pic!=null && pendingPhotos>=MAX_PHOTOS_IN_FLIGHT && Triage.assess(species,ownerText()+text).level<3){
            toast("已有两张照片正在分析，草稿已保留。稍后再发送，或移除照片先发文字。");return;
        }
        if(empty())visits.put(visit);
        else for(int i=0;i<visits.length();i++)if(visit==visits.optJSONObject(i)){visits.remove(i);visits.put(visit);break;}
        epoch++;
        JSONObject turn=obj("text",text,"photo",pic!=null);
        turns().put(turn);set(visit,"time",System.currentTimeMillis());
        if(pic!=null){
            thumbnails.put(turn,Vision.shrink(pic,300));
            if(thumbnails.size()>8)thumbnails.remove(thumbnails.keySet().iterator().next());
        }
        Triage.Result r=Triage.assess(species,ownerText());
        set(turn,"title",r.title);set(turn,"summary",pic!=null&&r.level==0&&r.tags.length==0?"请核对照片线索，确认后的描述会用于初筛。":r.summary);set(turn,"care",r.care);set(turn,"ask",r.question);set(turn,"level",r.level);
        draft="";attached=null;
        final JSONObject which=visit;
        final String all=ownerText(),kind=species;
        boolean infer=r.level<3;
        if(infer)set(turn,"working",true);
        save();show(0);
        if(!infer)return;
        if(pic!=null)pendingPhotos++;
        local.execute(()->{
            if(Thread.currentThread().isInterrupted())return;
            String hint="";
            try{
                if(pic!=null){
                    String fast=Vision.inspect(getApplicationContext(),pic);
                    hint=fast;
                    if(fast.startsWith("CLIP")&&!fast.contains("未辨认出清晰")){
                        main.post(()->{if(!isDestroyed()){set(turn,"hint",fast);refresh(which);}});
                        hint=Engine.combine(fast,Engine.photo(this,pic));
                    }
                }else{
                    String summary=Engine.summary(this,kind,all);
                    hint="Qwen3.5 · 本机整理\n"+(summary.isEmpty()?"这次没有提取到可核对的症状，请以你的描述为准。":summary);
                }
            }catch(Exception|LinkageError|OutOfMemoryError e){
                android.util.Log.w("DermAI","On-device model "+e.getClass().getSimpleName());
                hint+=(hint.isEmpty()?"":"\n\n")+Engine.unavailable(e);
            }
            String result=hint;main.post(()->{
                if(pic!=null)pendingPhotos--;
                if(isDestroyed()||clearing||!containsVisit(which))return;
                turn.remove("working");set(turn,"hint",result);save();refresh(which);
            });
        });
    }
    boolean containsVisit(JSONObject which){
        for(int i=0;i<visits.length();i++)if(visits.optJSONObject(i)==which)return true;
        return false;
    }
    void refresh(JSONObject which){
        if(visit==which&&tab==0&&room==null&&stream!=null){
            boolean down=!timeline.canScrollVertically(1);stream.removeAllViews();conversation();if(down)bottom();
        }
    }
    int riskColor(int level){return level==3?RED:level==2?AMBER:level==1?TEAL:BLUE;}
    void conversation(){
        stream.setPadding(dp(16),dp(5),dp(16),dp(12));
        for(int i=0;i<turns().length();i++){
            JSONObject t=turns().optJSONObject(i);boolean last=i==turns().length()-1;
            LinearLayout line=put(stream,row(),10);line.setGravity(Gravity.END);
            LinearLayout bubble=add(line,col(),W,W,0,30,0,0,0);bubble.setBackground(blue(20));pad(bubble,15,11);
            if(t.optBoolean("photo")){
                Bitmap b=thumbnails.get(t);
                if(b==null)put(bubble,label("已分析的照片 · 未留存原图",14,WHITE,false),0);
                else{ImageView img=new ImageView(this);img.setImageBitmap(b);img.setScaleType(ImageView.ScaleType.CENTER_CROP);add(bubble,img,158,118);}
            }
            if(!t.optString("text").isEmpty())put(bubble,label(t.optString("text"),16,WHITE,false),t.optBoolean("photo")?7:0);
            int level=t.optInt("level"),color=riskColor(level);
            LinearLayout card=block(stream);
            if(level==3)card.setBackground(round(0xfffff7f7,20,0xffffc4c4));
            LinearLayout head=put(card,row(),0);
            add(head,icon(level==3?R.drawable.i_triangle_alert:R.drawable.i_sparkles,color,20),20,20);
            gap(head,7);add(head,label(t.optString("title"),16,color,true),0,W,1,0,0,0,0);
            if(last){
                String spoken=t.optString("summary")+t.optString("care")+t.optString("ask");
                LinearLayout read=row();read.setGravity(C);
                add(read,icon(R.drawable.i_volume_2,BLUE,17),18,18);gap(read,4);
                add(read,label("朗读",13,BLUE,false),W,W);
                add(head,tap(read,()->talk.readAloud(spoken)),64,37);
            }else add(head,label("知爪初筛",12,MUTED,false),W,W);
            boolean photoOnly=t.optBoolean("photo")&&t.optString("text").isEmpty()&&level==0;
            if(!photoOnly||t.optString("hint").isEmpty())put(card,label(t.optString("summary"),15,NAVY,false),10);
            if(level>=2&&last){
                TextView h=put(card,button("查找附近宠物医院",true,()->show(1)),12);if(level==3)h.setBackground(round(RED,16,0));
            }
            if(!t.optString("hint").isEmpty()){
                TextView v=put(card,label(t.optString("hint"),14,NAVY,false),12);v.setBackground(round(0xfff0f6ff,13,0));pad(v,12,10);
            }
            if(t.optBoolean("working")){
                ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
                p.setIndeterminate(true);add(card,p,F,6,0,0,12,0,0);
                put(card,label(t.optBoolean("photo")&&t.optString("hint").isEmpty()?"正在检查照片清晰度…":Engine.ready(this)?"千问正在本机分析…":"正在准备本机模型，首次加载需要一些时间…",13,BLUE,false),6);
            }
            if(last&&!photoOnly&&!t.optString("care").isEmpty())put(card,note(t.optString("care")),10);
            String q=t.optString("ask");
            if(last&&level!=3){
                if(t.optBoolean("photo")&&!t.optBoolean("working")&&t.optString("text").isEmpty()&&level==0){
                    String hint=t.optString("hint");
                    for(String cue:new String[]{"局部发红","毛发稀疏","皮屑或结痂","皮肤破损"}){
                        if(hint.contains("与「"+cue+"」外观相似")){
                            put(card,button("我确认有"+cue,false,()->submit("我确认有"+cue+(draft.trim().isEmpty()?"":"，"+draft),attached)),10);
                        }
                    }
                }
                if(!q.isEmpty())put(card,label(q,16,NAVY,true),11);
                suggestions(card,q);
                LinearLayout actions=put(card,row(),12);
                add(actions,button("查阅资料",false,this::evidence),0,W,1,0,0,0,0);
                add(actions,button("问诊小结",false,this::summary),0,W,1,10,0,0,0);
            }
        }
    }
    void choosePet(){
        Sheet sh=new Sheet("选择宠物");
        put(sh.body,note("切换宠物会另开问诊，已有记录保留在档案中。"),1);
        for(int i=0;i<pets.length();i++){
            JSONObject p=pets.optJSONObject(i);String name=p.optString("name"),kind=p.optString("kind");
            LinearLayout line=put(sh.body,row(),8);
            LinearLayout pick=add(line,col(),0,W,1,0,0,0,0);
            item(pick,kind.equals("cat")?R.drawable.i_cat:R.drawable.i_dog,name,kind.equals("cat")?"猫咪":"狗狗",sh.done(()->select(name,kind)));
            add(line,btn(R.drawable.i_trash_2,"移除宠物",MUTED,44,20,()->confirm("移除 "+name+"？","只移除宠物快捷入口，档案可单独删除。","移除",()->{
                for(int j=0;j<pets.length();j++)if(pets.optJSONObject(j)==p){pets.remove(j);break;}
                sh.d.dismiss();if(pet.equals(name))select("","unknown");else save();
            })),44,44);
        }
        if(!pet.isEmpty())sh.choice(R.drawable.i_paw_print,"暂不指定宠物","仅按描述初筛",()->select("","unknown"));
        EditText name=put(sh.body,field("宠物昵称（选填）"),13);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        LinearLayout buttons=put(sh.body,row(),12);
        for(String kind:new String[]{"cat","dog"}){
            boolean isCat=kind.equals("cat");String title=isCat?"猫咪":"狗狗";
            add(buttons,button("添加"+title,false,()->{
                String n=name.getText().toString().trim();if(n.isEmpty())n=title;
                for(int i=0;i<pets.length();i++)if(n.equals(pets.optJSONObject(i).optString("name"))){toast("昵称已存在，请直接选择或换个名字");return;}
                pets.put(obj("name",n,"kind",kind));sh.d.dismiss();select(n,kind);
            }),0,W,1,isCat?0:12,0,0,0);
        }
    }
    void select(String n,String kind){
        pet=n;species=kind;String text=draft;Bitmap photo=attached;
        fresh();draft=text;attached=photo;save();show(0);
    }
    String date(JSONObject v){return new SimpleDateFormat("MM月dd日  HH:mm",Locale.CHINA).format(new Date(v.optLong("time")));}
    void history(LinearLayout b){
        put(b,note(readOnly?"档案暂时无法解密，本次问诊仅在内存中使用。":"问诊记录加密保存在这台手机上"),8);
        item(block(b),petIcon(),pet.isEmpty()?"添加宠物":pet,"选择宠物并开始新问诊",this::choosePet);
        LinearLayout title=put(b,row(),24);add(title,label("问诊记录",18,NAVY,true),W,W);grow(title);
        add(title,label(visits.length()+" 次",14,MUTED,false),W,W);
        if(visits.length()==0){
            LinearLayout blank=block(b);blank.setGravity(C);
            add(blank,new Orb(this),F,120);
            put(blank,centered("还没有问诊记录",17,NAVY,true),5);put(blank,centered("拍照或描述症状后，会自动整理在这里",14,MUTED,false),7);
            put(blank,button("开始问诊",true,()->show(0)),18);return;
        }
        for(int i=visits.length()-1;i>=0;i--){
            int idx=i;JSONObject j=visits.optJSONObject(i);
            JSONArray a=j.optJSONArray("turns");if(a==null||a.length()==0)continue;
            JSONObject last=a.optJSONObject(a.length()-1),first=a.optJSONObject(0);
            LinearLayout box=block(b);LinearLayout line=put(box,row(),0);
            String name=j.optString("pet");add(line,label(name.isEmpty()?"未指定宠物":name,16,NAVY,true),0,W,1,0,0,0,0);
            add(line,label(date(j),13,MUTED,false),W,W);
            TextView desc=put(box,label(first.optString("text").isEmpty()?"照片问诊":first.optString("text"),16,NAVY,false),9);desc.setSingleLine(true);desc.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout bottom=put(box,row(),3);add(bottom,label(last.optString("title")+"  ·  "+a.length()+" 轮",14,riskColor(last.optInt("level")),false),W,W);grow(bottom);
            add(bottom,btn(R.drawable.i_trash_2,"删除记录",MUTED,44,19,()->confirm("删除本次记录？","删除后无法恢复。","删除",()->{
                visits.remove(idx);if(visit==j)fresh();save();show(2);
            })),44,44);
            tap(box,()->{fresh();visit=j;pet=j.optString("pet");species=j.optString("species","unknown");show(0);});
        }
    }
    void summary(){
        Sheet sh=new Sheet("问诊小结");
        JSONObject last=turns().optJSONObject(turns().length()-1);
        put(sh.body,label((pet.isEmpty()?"未指定宠物":pet)+"  ·  "+date(visit),14,MUTED,false),0);
        put(sh.body,label(last.optString("title"),19,riskColor(last.optInt("level")),true),12);
        put(sh.body,label("主人描述",15,NAVY,true),17);
        String text=ownerText().trim();put(sh.body,note(text.isEmpty()?"仅提供了照片，原图未保存。":text),8);
        put(sh.body,label("初筛建议",15,NAVY,true),14);
        put(sh.body,note(last.optString("summary")+"\n"+last.optString("care")),8);
        put(sh.body,button("查找宠物医院",true,sh.done(()->show(1))),18);
    }
    void evidence(){
        String animal=species;String[] tags=Triage.assess(animal,ownerText()).tags;
        if(tags.length==0){toast("请补充发红、抓挠或掉毛等具体表现后再查阅");return;}
        confirm("联网查阅兽医资料","本次只用犬猫类别和标准症状词检索康奈尔大学兽医学院及 PubMed。不会上传原话、照片或位置。","查阅",()->{
            Sheet s=new Sheet("相关资料");
            TextView status=put(s.body,note("正在从原始来源核对资料…"),7);
            workers.execute(()->{
                try{
                    JSONArray articles=Evidence.search(animal,tags);
                    main.post(()->{
                        if(!s.d.isShowing())return;
                        status.setText(articles.length()==0?"没有找到可核实的资料，请稍后再试。":"仅作背景阅读，请让兽医结合检查判断病因。");
                        for(int i=0;i<articles.length();i++){
                            JSONObject a=articles.optJSONObject(i);
                            String link=a.optString("url");
                            if(link.startsWith("https://www.vet.cornell.edu/")||link.startsWith("https://pubmed.ncbi.nlm.nih.gov/"))
                                item(s.body,R.drawable.i_external_link,a.optString("title"),a.optString("source")+" · "+a.optString("snippet"),()->open(link));
                        }
                    });
                }catch(Exception e){main.post(()->status.setText("暂时无法核实在线资料。请检查网络后重试。"));}
            });
        });
    }
    boolean open(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));return true;}
        catch(Exception ex){if(url.startsWith("https"))toast("没有可用的地图或浏览器应用");return false;}
    }
    boolean emergency(){return !empty()&&turns().optJSONObject(turns().length()-1).optInt("level")==3;}
    void hospital(LinearLayout b){
        boolean urgent=emergency();
        put(b,note("先致电确认接诊能力和营业时间"),8);
        LinearLayout card=block(b);
        if(urgent){card.setBackground(round(0xfffff3f4,22,0xffffc4cf));put(card,label("建议立即前往宠物急诊",19,RED,true),0);}
        else {
            LinearLayout hd=put(card,row(),0);add(hd,icon(R.drawable.i_map_pin,BLUE,25),25,25);gap(hd,7);
            add(hd,label("在地图中找医院",19,NAVY,true),W,W);
        }
        put(card,note("只在点击后定位。地图搜索会打开外部应用。查名单时仅用大致坐标，不保存位置。"),12);
        TextView near=put(card,button(urgent?"用地图找 24 小时急诊":"查询附近医院名单",true,()->{if(urgent)locate(true,false);else nearbyList();}),15);
        if(urgent)near.setBackground(round(RED,16,0));
        put(card,button(urgent?"查询附近医院名单":"用地图找 24 小时急诊",false,()->{if(urgent)nearbyList();else locate(true,false);}),10);
        LinearLayout manual=block(b);put(manual,label("手动选择地点",17,NAVY,true),0);
        EditText area=put(manual,field("城市、区县或街道"),11);
        put(manual,button("在高德地图搜索",false,()->{
            String place=area.getText().toString().trim();if(place.isEmpty()){area.setError("请输入地区");return;}
            map(place,urgent,null);
        }),10);
        put(manual,button("按地区查询医院名单",false,()->{
            String place=area.getText().toString().trim();if(place.isEmpty()){area.setError("请输入地区");return;}
            confirm("查询医院","将地区名称交给 OpenStreetMap 的 Photon 和 Overpass 服务查询。不会发送问诊记录。","继续",()->directory(place,urgent,null));
        }),10);
        LinearLayout ready=block(b);
        put(ready,label("出发前准备",16,NAVY,true),0);
        put(ready,note("带上变化前后的照片、近期用过的药品包装和驱虫记录。急症请直接出发，不用等待线上分析。"),8);
    }
    void nearbyList(){
        confirm("查询附近医院","将大致坐标（保留两位小数）交给 OpenStreetMap 的地图查询服务。名单可能不全，请先电话确认。","定位查询",()->locate(emergency(),true));
    }
    void directory(String area,boolean urgent,Location point){
        Sheet sh=new Sheet("宠物医院");
        TextView msg=put(sh.body,note("正在查询地图服务…"),6);
        put(sh.body,button(urgent?"用地图找急诊":"在地图中继续搜索",false,()->map(area,urgent,point)),8);
        put(sh.body,tap(label("© OpenStreetMap 贡献者  ↗",12,MUTED,false),()->open("https://www.openstreetmap.org/copyright")),10);
        workers.execute(()->{
            try{
                JSONArray found=Hospitals.find(area,point==null?null:point.getLatitude(),point==null?null:point.getLongitude());
                main.post(()->{
                    if(!sh.d.isShowing())return;
                    msg.setText(found.length()==0?"该地区暂无可核实的院址，请试试地图。":"以下为地图登记的兽医机构。请先电话确认营业时间和急诊能力。");
                    for(int i=0;i<Math.min(8,found.length());i++){
                        JSONObject h=found.optJSONObject(i);
                        String n=h.optString("name"),ph=h.optString("phone",""),addr=h.optString("address","");
                        String meters=h.isNull("distance")?"":String.format(Locale.CHINA,"直线约 %.1f 公里  ",h.optDouble("distance")/1000d);
                        item(sh.body,R.drawable.i_hospital,n,meters+addr,()->{
                            String geo="geo:"+h.optDouble("lat")+","+h.optDouble("lng")+"?q="+h.optDouble("lat")+","+h.optDouble("lng")+"("+Uri.encode(n)+")";
                            if(!open(geo))open("https://uri.amap.com/search?keyword="+Uri.encode(area+" "+n)+"&src=DermAI&callnative=1");
                        });
                        if(ph.matches("[0-9+ ()-]{5,28}"))put(sh.body,button("拨号  "+ph,false,()->open("tel:"+Uri.encode(ph))),2);
                    }
                });
            }catch(IllegalArgumentException e){main.post(()->msg.setText("请用中文填写城市、区县或公共地标，无需填写门牌号。"));}
            catch(Exception ex){main.post(()->msg.setText("查询未完成，请直接使用地图搜索。"));}
        });
    }
    void map(String area,boolean urgent,Location point){
        String keyword=area+(area.endsWith("医院")?"":(urgent?" 24小时宠物急诊":" 宠物医院"));
        String q=Uri.encode(keyword.trim());
        if(point!=null){
            String center=String.format(Locale.ROOT,"%.5f,%.5f",point.getLatitude(),point.getLongitude());
            if(open("geo:"+center+"?z=14&q="+q))return;
            toast("未找到系统地图应用，改由高德地图定位");
        }
        open("https://uri.amap.com/search?keyword="+q+"&view=list&src=DermAI&callnative=1");
    }
    boolean permission(String s){return checkSelfPermission(s)==PackageManager.PERMISSION_GRANTED;}
    void permit(String[] names,Runnable yes){
        for(String name:names)if(!permission(name)){granted=yes;requestPermissions(names,PERMISSION);return;}yes.run();
    }
    Runnable afterResume;
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code!=PERMISSION||granted==null)return;Runnable r=granted;granted=null;
        boolean ok=results.length==names.length&&names.length>0;
        for(int i=0;i<results.length;i++)if(results[i]!=PackageManager.PERMISSION_GRANTED){
            if(names[i].equals(Manifest.permission.ACCESS_FINE_LOCATION)&&permission(Manifest.permission.ACCESS_COARSE_LOCATION))continue;
            ok=false;
        }
        if(ok){if(resumed)r.run();else afterResume=r;}
        else {voiceEnded();toast("未获得权限。可改用相册、文字或手动输入地区。");}
    }
    void stopLocation(){
        locating=false;if(locator!=null){getSystemService(LocationManager.class).removeUpdates(locator);locator=null;}
    }
    void locate(boolean urgent,boolean list){
        if(!permission(Manifest.permission.ACCESS_COARSE_LOCATION)){
            permit(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION},()->locate(urgent,list));return;
        }
        if(locating)return;locating=true;toast("正在定位…");
        LocationManager m=getSystemService(LocationManager.class);
        locator=new LocationListener(){
            public void onLocationChanged(Location p){if(this!=locator)return;stopLocation();if(list)directory("",urgent,p);else map("",urgent,p);}
            public void onProviderEnabled(String p){}public void onProviderDisabled(String p){}
            public void onStatusChanged(String p,int s,Bundle b){}
        };
        LocationListener thisTry=locator;boolean started=false;
        for(String provider:new String[]{"network","gps","fused"}){
            try{
                if(!m.isProviderEnabled(provider))continue;
                Location p=m.getLastKnownLocation(provider);
                if(p!=null&&SystemClock.elapsedRealtimeNanos()-p.getElapsedRealtimeNanos()<120000000000L){locator.onLocationChanged(p);return;}
                m.requestLocationUpdates(provider,0,0,locator,Looper.getMainLooper());started=true;
            }catch(Exception ignored){}
        }
        main.postDelayed(()->{if(thisTry==locator){stopLocation();toast("暂时无法定位，请输入地区或检查定位开关");}},started?9500:1);
    }
    TextView statusLine;
    void settings(LinearLayout b){
        put(b,note("知爪 DermAI  ·  独立版 2.0.1"),8);
        LinearLayout device=block(b);
        LinearLayout line=put(device,row(),0);
        add(line,icon(R.drawable.i_cpu,BLUE,24),24,24);gap(line,10);
        add(line,label("本机 AI 引擎",19,NAVY,true),W,W);grow(line);
        TextView badge=add(line,label("支持离线",12,TEAL,true),W,W);badge.setBackground(round(0xffe6faf4,11,0));pad(badge,9,5);
        put(device,note("权重随应用安装，首次使用会在设备内准备模型。请保留至少 1.2 GB 可用空间。"),10);
        statusLine=put(device,label(diagnostics,14,NAVY,false),9);
        statusLine.setLineSpacing(dp(5),1.07f);
        statusLine.setVisibility(diagnostics.isEmpty()?View.GONE:View.VISIBLE);
        put(device,button("运行离线自检",false,this::checkModels),10);
        LinearLayout suite=block(b);
        item(suite,R.drawable.i_sparkles,"Qwen3.5 · 0.8B","图文理解  ·  Q4_K_M  ·  "+Engine.speed(),()->info("千问图文理解","普通话和文字主诉会在本机整理。照片通过画质和主体检查后，可由千问与 CLIP 对比可见线索。图片提示需要本人确认，不会直接改变急症分级。"));
        item(suite,R.drawable.i_camera,"CLIP · ViT-B/32","照片比对和视频抽帧",()->info("本机影像分析","视频中使用轻量模型连续抽帧检查。拍摄当前画面并发送，可以让图文模型一起分析。光线和毛色可能导致误判。"));
        item(suite,R.drawable.i_audio_lines,"Zipformer + MeloTTS","中文语音识别与播报",()->info("离线语音","点麦克风后说话，停顿时自动转写。视频中开启麦克风后，可以逐轮交谈。原始录音只在内存中处理。"));
        LinearLayout more=block(b);
        item(more,R.drawable.i_lock_keyhole,"隐私与数据",readOnly?"档案读取失败，本次仅临时使用":"档案在这台设备上加密保存",()->info("隐私与数据","图文、视频和语音由本机处理，不上传媒体或主诉。文字和初筛记录用设备密钥加密。卸载将删除档案。只有主动检索资料、查询医院或打开外部链接时才使用网络。"));
        item(more,R.drawable.i_shield_check,"使用须知与开源许可","仅用于犬猫健康初筛",this::about);
        item(more,R.drawable.i_trash_2,"清除全部档案","包括宠物和问诊记录",()->confirm("清除全部档案？",readOnly?"原档案暂时无法解密。清除会永久删除原文件和本次临时记录。":"删除后无法恢复。","清除",this::clearRecords));
    }
    void clearRecords(){
        if(clearing)return;
        clearing=true;
        AlertDialog progress=new AlertDialog.Builder(this).setMessage("正在清除本机档案…").setCancelable(false).show();
        vault.clear(()->main.post(()->{
            clearing=false;
            if(isDestroyed())return;
            progress.dismiss();readOnly=false;
            visits=new JSONArray();pets=new JSONArray();pet="";species="unknown";fresh();
            toast("本机档案已清除");show(3);
        }),()->main.post(()->{
            clearing=false;
            if(isDestroyed())return;
            progress.dismiss();toast("无法确认删除，请检查存储空间并重试。");
        }));
    }
    void checkStatus(String s,boolean done){
        main.post(()->{
            if(isDestroyed())return;
            diagnostics=s;if(done)checking=false;
            if(tab==3&&statusLine!=null){statusLine.setVisibility(View.VISIBLE);statusLine.setText(s);}
        });
    }
    void checkModels(){
        if(checking){toast("自检正在进行中");return;}
        checking=true;
        checkStatus("1 / 3 · 正在准备语音模型，首次运行需要一点时间…",false);
        local.execute(()->{
            String report="";
            long start=SystemClock.elapsedRealtime();
            try{
                String sample="我的小狗皮肤发红，一直在抓。";
                byte[] wav=Speech.speak(this,sample);
                if(wav.length<12000)throw new java.io.IOException();
                report="语音合成完成 · 正在回听测试句…";
                checkStatus(report,false);
                String text=Speech.hear(this,Speech.resample(wav));
                report="语音回听 · "+(text.isEmpty()?"未识别":text)+"\n";
            }catch(Throwable error){report="语音测试未完成 · "+error.getClass().getSimpleName()+"\n";}
            checkStatus(report+"2 / 3 · 正在运行文字推理…",false);
            try{
                String raw=Engine.summary(this,"dog","这只小狗的左耳发红，最近反复抓耳朵。");
                report+="文字推理 · "+(raw.isEmpty()?"已完成，未提取线索":raw)+"\n";
            }catch(Throwable error){report+="文字测试未完成 · "+error.getClass().getSimpleName()+"\n";}
            checkStatus(report+"3 / 3 · 正在检查图像模型…",false);
            try{
                Bitmap test=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
                Canvas c=new Canvas(test);Paint p=new Paint();c.drawColor(0xffc4d9fb);
                for(int i=0;i<256;i+=12){p.setColor(0xff124b88);c.drawRect(i,0,i+6,256,p);}
                String fast=Vision.inspect(this,test);
                if(!fast.startsWith("CLIP"))throw new java.io.IOException("CLIP");
                Engine.photo(this,test);
                report+="图像推理 · 两个模型均已运行";
            }catch(Throwable error){report+="图像测试未完成 · "+error.getClass().getSimpleName();}
            checkStatus(report+"\n合成样本测试 · "+((SystemClock.elapsedRealtime()-start)/1000)+" 秒",true);
        });
    }
    void info(String title,String detail){Sheet sh=new Sheet(title);put(sh.body,label(detail,15,MUTED,false),8);put(sh.body,button("知道了",false,sh.d::dismiss),18);}
    void about(){
        Sheet sh=new Sheet("关于知爪");
        put(sh.body,note("本应用提供健康信息和就医分流，不能代替执业兽医面诊。请勿根据图片或模型结果自行给药。模型未做临床验证。"),4);
        for(String n:new String[]{"Qwen","llama","CLIP","onnxruntime","lucide","语音识别","语音合成"})sh.choice(R.drawable.i_book_open,n,"查看开源许可",()->{
            try(java.io.InputStream in=getAssets().open(n.equals("语音识别")?"speech/ASR-LICENSE.txt":n.equals("语音合成")?"speech/TTS-LICENSE.txt":"LICENSE-"+n+".txt");Scanner s=new Scanner(in,"UTF-8")){
                info(n,s.useDelimiter("\\A").next());
            }catch(Exception ex){toast("许可文件无法读取");}
        });
    }
    void gallery(){
        hideKeys();Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try{startActivityForResult(i,IMAGE);}catch(Exception e){toast("无法打开文件选择器，请尝试拍照");}
    }
    @Override protected void onActivityResult(int rc,int result,Intent data){
        super.onActivityResult(rc,result,data);
        if(rc==IMAGE&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri uri=data.getData();int token=++epoch;toast("正在读取照片…");
            workers.execute(()->{
                try{
                    Bitmap image=Vision.read(this,uri);
                    main.post(()->{if(token==epoch&&!isDestroyed()){attached=image;show(0);}});
                }catch(Exception|OutOfMemoryError ex){main.post(()->toast("照片无法读取，请换一张清晰的原图"));}
            });
        }
    }
    void video(){
        if(emergency()){show(1);return;}
        String detail="约每 5 秒在本机分析一帧。开启麦克风可以直接说话，知爪会用中文回答。";
        confirm("视频问诊",detail+"麦克风默认关闭。普通对话结束后转写放入草稿，核对后再发送。急症信号会立即进入分级提示。不会录制整段视频。仅为 AI 初筛，无真人兽医在线。","开始取景",()->camera(1));
    }
    void camera(int mode){
        hideKeys();
        permit(new String[]{Manifest.permission.CAMERA},()->{
            if(room!=null||!resumed)return;room=new CameraRoom(this,mode);room.start();
        });
    }
    void appendVoiceDraft(String words){
        String value=words.trim();
        if(value.isEmpty())return;
        draft=draft.isEmpty()?value:draft+"，"+value;
        if(resumed)toast("已加入草稿，请核对转写后发送");
    }
    void voiceResult(String text,boolean live){
        if(!live){
            if(editor!=null){appendVoiceDraft(text);show(0);}
            return;
        }
        if(room==null)return;
        Triage.Result r=Triage.assess(species,ownerText()+room.words+text);
        if(r.level==3){
            String msg=room.words+text;room.words="";
            String previous=draft; Bitmap photo=attached;
            room.end();submit(msg,null);
            if(!previous.isEmpty()||photo!=null){draft=previous;attached=photo;show(0);}
            return;
        }
        room.words+=text+"\n";
        if(room.words.length()>=DRAFT_LIMIT){room.end();return;}
        String visible=Engine.cue(room.latestHint);
        String visual=!visible.isEmpty()&&r.level==0&&!text.contains(visible)?"镜头里可能有"+visible+"，请核对。":"";
        String answer=r.level>=2?r.summary:visual+(r.question.isEmpty()?r.summary:r.question);
        room.response.setText("你说 · "+text+"\n"+answer);talk.reply(answer);
    }
    void voiceStatus(String msg){if(room!=null)room.status.setText(msg);}
    void voiceEnded(){if(room!=null)room.muted();}
}
