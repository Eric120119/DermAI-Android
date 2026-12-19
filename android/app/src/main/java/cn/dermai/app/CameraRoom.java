package cn.dermai.app;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.os.SystemClock;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import static cn.dermai.app.Ui.*;

/** TextureView viewfinder. Only the selected frame passes back to the chat. */
@SuppressWarnings("deprecation")
final class CameraRoom implements TextureView.SurfaceTextureListener {
    private static final int INK=0xff08162b, FROST=0xffbcd9ff, GLASS=0x253e729c;
    private static final long INTERVAL=5000L;
    final MainActivity a;
    final int mode;
    final TextureView texture;
    final TextView status,response,detail;
    String words="",latestHint="";
    private final FrameLayout stage,preview;
    private final Finder finder;
    private final TextView count,notice;
    private ImageView mic,swap,snap;
    private TextView micLabel;
    private LinearLayout stillTips;
    private Camera camera;
    private boolean front,ended,suspended,listening,ready,busy;
    private int bufferW,bufferH,checked;
    private volatile int generation;
    private long lastStamp,lastSample;
    private final Runnable tick=this::sample;

    CameraRoom(MainActivity owner,int mode){
        this.a=owner;
        this.mode=mode==1?1:0;
        stage=new FrameLayout(a);
        preview=new FrameLayout(a);
        texture=new TextureView(a);
        finder=new Finder();
        status=a.centered(mode==1?"麦克风已关闭":"对准患处，轻触画面对焦",13,FROST,false);
        response=a.label("",14,WHITE,false);
        detail=a.label("",14,WHITE,false);
        count=a.label("正在准备镜头",13,0xff85deff,true);
        notice=a.centered("正在启动镜头…",15,WHITE,false);
    }

    void start(){
        a.base.setVisibility(View.INVISIBLE);
        stage.setBackgroundColor(INK);
        stage.setClickable(true);
        stage.setKeepScreenOn(true);
        LinearLayout root=a.col(),head=a.row(),body=a.col(),panel=a.col();
        stage.addView(root,new FrameLayout.LayoutParams(F,F));
        head.setBackground(gradient(0xff142b48,0xff08162b));
        a.pad(head,12,5);
        addRound(head,R.drawable.i_x,"退出取景",this::end);
        LinearLayout title=a.add(head,a.col(),0,W,1,6,0,6,0);
        title.setGravity(C);
        a.put(title,oneLine(a.centered(mode==1?"视频问诊":"拍摄患处",17,WHITE,true)),0);
        a.put(title,oneLine(status),2);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        swap=addRound(head,R.drawable.i_switch_camera,"切换前后镜头",this::swapLens);
        a.add(root,head,F,W);
        a.add(root,body,F,0,1,0,0,0,0);
        preview.setBackgroundColor(0xff09182b);
        preview.setClipChildren(true);
        preview.addView(texture,new FrameLayout.LayoutParams(F,F,C));
        preview.addView(finder,new FrameLayout.LayoutParams(F,F));
        preview.addView(notice,new FrameLayout.LayoutParams(F,F));
        texture.setSurfaceTextureListener(this);
        texture.setContentDescription("取景预览，轻触对焦");
        texture.setFocusable(true);
        texture.setOnClickListener(v->focus());
        preview.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l!=or-ol || b-t!=ob-ot) fitPreview();
        });
        panel.setBackground(gradient(0xf8132a47,0xff08162b));
        a.add(body,preview,F,0,1,0,0,0,0);
        a.add(body,panel,F,mode==1?222:114);
        body.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int w=r-l,h=b-t;
            if(w<1 || h<1 || ended) return;
            boolean wide=w>h && w>=a.dp(470);
            if(stillTips!=null)stillTips.setVisibility(wide && h>=a.dp(320) ? View.VISIBLE : View.GONE);
            int pw=wide?Math.min(a.dp(368),Math.max(a.dp(224),Math.round(w*.34f))):F;
            int ph=wide?F:mode==1?Math.min(a.dp(250),Math.max(a.dp(165),Math.round(h*.36f))):a.dp(118);
            LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)panel.getLayoutParams();
            if(p.width==pw && p.height==ph) return;
            body.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
            preview.setLayoutParams(new LinearLayout.LayoutParams(wide?0:F,wide?F:0,1));
            panel.setLayoutParams(new LinearLayout.LayoutParams(pw,ph));
        });
        if(mode==1) livePanel(panel); else stillPanel(panel);
        enableCapture(false);
        a.stage.addView(stage,new FrameLayout.LayoutParams(F,F));
    }

    private TextView oneLine(TextView t){
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private GradientDrawable gradient(int top,int bottom){
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});
    }

    private ImageView addRound(LinearLayout box,int icon,String desc,Runnable onTap){
        ImageView v=a.btn(icon,desc,WHITE,48,22,onTap);
        v.setBackground(a.round(GLASS,24,0x3678bcff));
        return a.add(box,v,48,48);
    }

    private void stillPanel(LinearLayout panel){
        panel.setGravity(C);
        stillTips=a.col();
        stillTips.setVisibility(View.GONE);
        stillTips.setBackground(a.round(0x46122e50,18,0x405396d2));
        a.pad(stillTips,14,14);
        a.put(stillTips,a.label("拍摄建议",15,0xff9bdcff,true),0);
        int[] symbols={R.drawable.i_focus,R.drawable.i_hand,R.drawable.i_camera};
        String[] tips={"让患处对准取景框中心","轻轻拨开遮挡的毛发","等画面稳定再按快门"};
        for(int i=0;i<tips.length;i++){
            LinearLayout line=a.put(stillTips,a.row(),10);
            a.add(line,a.icon(symbols[i],FROST,17),17,17);
            a.add(line,oneLine(a.label(tips[i],13,WHITE,false)),0,W,1,8,0,0,0);
        }
        a.add(panel,stillTips,F,W,0,12,0,12,22);
        a.add(panel,oneLine(a.centered("用自然光拍摄，尽量避开反光",14,FROST,false)),F,W);
        snap=a.btn(R.drawable.i_camera,"拍摄照片并带回问诊",INK,66,26,this::still);
        snap.setBackground(a.round(WHITE,33,0xff94cfff));
        a.add(panel,snap,66,66,0,0,10,0,0);
    }

    private void livePanel(LinearLayout panel){
        panel.setPadding(a.dp(10),a.dp(7),a.dp(10),a.dp(6));
        LinearLayout block=a.col();
        block.setBackground(a.round(0x46122e50,16,0x275396d2));
        a.pad(block,12,7);
        LinearLayout heading=a.row();
        a.add(heading,a.icon(R.drawable.i_scan_line,0xff85deff,16),16,16);
        a.add(heading,oneLine(count),0,W,1,6,0,0,0);
        a.add(block,heading,F,W);
        a.put(block,a.label("呼吸困难或虚脱时，请立即就医",12,0xffffc6b2,false),4);
        LinearLayout transcript=a.col();
        detail.setText("让患处保持在框内，手机将约每 5 秒检查一帧。");
        a.put(transcript,detail,3);
        response.setTextColor(0xffd3e7ff);
        response.setVisibility(View.GONE);
        response.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.put(transcript,response,8);
        ScrollView scroller=a.scroll(transcript);
        scroller.setFillViewport(false);
        scroller.setVerticalScrollBarEnabled(true);
        a.add(block,scroller,F,0,1,0,0,0,0);
        response.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int i,int n,int m){}
            public void onTextChanged(CharSequence s,int i,int n,int m){}
            public void afterTextChanged(Editable s){
                response.setVisibility(s.length()==0?View.GONE:View.VISIBLE);
                scroller.post(()->{if(active()) scroller.fullScroll(View.FOCUS_DOWN);});
            }
        });
        a.add(panel,block,F,0,1,0,0,0,0);
        LinearLayout tools=a.row();
        tools.setGravity(C);
        a.add(panel,tools,F,W,0,0,7,0,0);
        mic=a.btn(R.drawable.i_mic_off,"开启语音对话",WHITE,50,22,this::toggleMic);
        micLabel=control(tools,mic,"开启语音");
        muted();
        ImageView stop=a.btn(R.drawable.i_phone_off,"结束视频问诊",WHITE,52,24,this::end);
        stop.setBackground(a.round(0xffdd4661,26,0x66ff98ae));
        control(tools,stop,"结束");
        snap=a.btn(R.drawable.i_camera,"拍照并带回问诊",INK,50,22,this::still);
        snap.setBackground(a.round(WHITE,25,0));
        control(tools,snap,"拍照带回");
    }

    private TextView control(LinearLayout row,ImageView button,String caption){
        LinearLayout col=a.col();
        col.setGravity(C);
        a.add(row,col,0,W,1,0,0,0,0);
        a.add(col,button,W,W);
        col.setOnClickListener(v->{if(button.isEnabled())button.performClick();});
        col.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        col.setFocusable(false);
        TextView t=oneLine(a.centered(caption,12,FROST,false));
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return a.add(col,t,F,W,0,0,3,0,0);
    }

    private boolean active(){
        return !ended && !suspended && a.resumed && a.room==this && !a.isDestroyed() && !a.isFinishing();
    }

    private void toggleMic(){
        if(!active())return;
        if(listening){
            a.talk.stop();
            muted();
        }else{
            listening=true;
            mic.setImageResource(R.drawable.i_mic);
            mic.setContentDescription("关闭麦克风");
            mic.setBackground(a.blue(25));
            micLabel.setText("静音");
            a.talk.start(true);
        }
    }

    void muted(){
        listening=false;
        if(mic!=null){
            mic.setImageResource(R.drawable.i_mic_off);
            mic.setContentDescription("开启语音对话");
            mic.setBackground(a.round(0x36598fc8,25,0x488dc4ff));
            micLabel.setText("开启语音");
            status.setText("麦克风已关闭");
        }
    }

    private void enableCapture(boolean enabled){
        ready=enabled;
        snap.setEnabled(enabled);
        snap.setAlpha(enabled?1f:.48f);
        finder.setVisibility(enabled?View.VISIBLE:View.INVISIBLE);
        notice.setVisibility(enabled?View.GONE:View.VISIBLE);
        finder.invalidate();
    }

    private void swapLens(){
        if(!active()) return;
        front=!front;
        close();
        resumePreview();
    }

    private void focus(){
        if(!active() || !ready || camera==null)return;
        finder.focusTime=SystemClock.uptimeMillis();
        finder.invalidate();
        try {
            int token=generation;
            camera.cancelAutoFocus();
            camera.autoFocus((ok,c)->{
                if(generation==token && active() && c==camera){
                    try {c.cancelAutoFocus();}catch(RuntimeException ignored){}
                }
            });
        } catch(RuntimeException ignored) {}
    }

    /** The visible camera is center-cropped to fill preview, retaining the original aspect ratio. */
    private void fitPreview(){
        int w=preview.getWidth(),h=preview.getHeight();
        if(camera==null || bufferW<=0 || bufferH<=0 || w<=0 || h<=0) return;
        float scale=Math.max(w/(float)bufferW,h/(float)bufferH);
        int tw=Math.round(bufferW*scale),th=Math.round(bufferH*scale);
        if(texture.getLayoutParams().width!=tw || texture.getLayoutParams().height!=th)
            texture.setLayoutParams(new FrameLayout.LayoutParams(tw,th,C));
    }

    /** Capture the same crop seen in the viewfinder, never the surrounding controls. */
    private Bitmap frame(boolean forAnalysis){
        if(!active() || !ready || camera==null || !texture.isAvailable())return null;
        int tw=texture.getWidth(),th=texture.getHeight();
        if(tw<=0 || th<=0 || preview.getWidth()<1 || preview.getHeight()<1)return null;
        int w=Math.min(tw,preview.getWidth()),h=Math.min(th,preview.getHeight());
        if(forAnalysis)w=h=Math.min(Math.min(w,h),Math.round(finder.side()));
        if(w<=0 || h<=0)return null;
        float ratio=Math.min(1f,(forAnalysis?900f:1728f)/Math.max(tw,th));
        try{
            Bitmap raw=texture.getBitmap(Math.round(tw*ratio),Math.round(th*ratio));
            if(raw==null)return null;
            w=Math.min(raw.getWidth(),Math.max(1,Math.round(w*ratio)));
            h=Math.min(raw.getHeight(),Math.max(1,Math.round(h*ratio)));
            Bitmap crop=Bitmap.createBitmap(raw,(raw.getWidth()-w)/2,(raw.getHeight()-h)/2,w,h);
            if(crop!=raw)raw.recycle();
            return crop;
        }catch(RuntimeException|OutOfMemoryError ex){return null;}
    }

    private void still(){
        Bitmap b=frame(false);
        if(b==null){a.toast("请等画面就绪再试");return;}
        end();
        Runnable use=()->{a.attached=b;a.show(0);};
        if(a.attached==null)use.run();
        else a.confirm("替换待发送的照片？","取消将保留之前的照片和文字草稿。","替换",use);
    }

    private void schedule(long delay){
        a.main.removeCallbacks(tick);
        if(mode==1 && active() && ready && camera!=null && !busy)a.main.postDelayed(tick,delay);
    }

    private void sample(){
        if(mode!=1 || !active() || busy || !ready || camera==null)return;
        if(lastStamp==lastSample){schedule(600);return;}
        Bitmap picture=frame(true);
        if(picture==null){schedule(650);return;}
        lastSample=lastStamp;
        busy=true;
        count.setText("正在分析第 "+(checked+1)+" 帧");
        int token=generation;
        long started=SystemClock.uptimeMillis();
        try{
            a.workers.execute(()->{
                String value=null;
                try {
                    if(generation==token)value=Vision.inspect(a,picture);
                }catch(RuntimeException|LinkageError|OutOfMemoryError ignored){
                    // A camera or model failure is never a positive result.
                }finally{picture.recycle();}
                String result=value;
                a.main.post(()->{
                    busy=false;
                    if(!active())return;
                    if(token!=generation){schedule(600);return;}
                    if(result==null || result.trim().isEmpty()){
                        latestHint="";
                        count.setText("手机分析暂不可用");
                        detail.setText("稍后将自动重试，也可以拍照带回问诊。");
                    }else{
                        checked++;
                        latestHint=result;
                        count.setText("手机离线  ·  已检查 "+checked+" 帧");
                        detail.setText(result);
                    }
                    schedule(Math.max(900,INTERVAL-(SystemClock.uptimeMillis()-started)));
                });
            });
        }catch(RejectedExecutionException e){
            busy=false;
            picture.recycle();
            if(active()) count.setText("本机分析已停止");
        }
    }

    void resumePreview(){
        suspended=false;
        if(active() && camera==null && texture.isAvailable())open(texture.getSurfaceTexture());
    }

    void pausePreview(){
        suspended=true;
        close();
    }

    private void open(SurfaceTexture surface){
        if(!active() || camera!=null || surface==null)return;
        notice.setText("正在启动镜头…");
        notice.setCompoundDrawables(null,null,null,null);
        notice.setClickable(false);
        notice.setFocusable(false);
        notice.setBackgroundColor(INK);
        count.setText("正在准备镜头");
        int token=++generation;
        try{
            int id=-1,other=-1;
            Camera.CameraInfo info=new Camera.CameraInfo();
            for(int i=0,n=Camera.getNumberOfCameras();i<n;i++){
                Camera.getCameraInfo(i,info);
                if((info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT)==front){
                    if(id<0)id=i;
                }else if(other<0)other=i;
            }
            boolean multiple=id>=0 && other>=0;
            swap.setEnabled(multiple);
            swap.setAlpha(multiple?1f:.4f);
            swap.setContentDescription(multiple?"切换前后镜头":"当前设备只有一个方向的镜头");
            if(id<0)id=other;
            if(id<0)throw new IllegalStateException();
            Camera.getCameraInfo(id,info);
            front=info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT;
            camera=Camera.open(id);
            camera.setErrorCallback((error,source)->{
                if(token==generation && source==camera && active())unavailable();
            });
            int screen=a.getWindowManager().getDefaultDisplay().getRotation()*90;
            int rot=front?(360-(info.orientation+screen)%360)%360:(info.orientation-screen+360)%360;
            camera.setDisplayOrientation(rot);
            Camera.Parameters p=camera.getParameters();
            Camera.Size size=p.getPreviewSize();
            double best=Double.MAX_VALUE;
            List<Camera.Size> sizes=p.getSupportedPreviewSizes();
            if(sizes!=null)for(Camera.Size s:sizes){
                double score=Math.abs(s.width-1440)+Math.abs(s.height-960);
                if(score<best){size=s;best=score;}
            }
            p.setPreviewSize(size.width,size.height);
            List<String> focus=p.getSupportedFocusModes();
            if(focus!=null && focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            bufferW=rot%180==0?size.width:size.height;
            bufferH=rot%180==0?size.height:size.width;
            fitPreview();
            camera.setPreviewTexture(surface);
            camera.startPreview();
            a.main.postDelayed(cameraTimeout,5500);
        }catch(Exception ex){unavailable();}
    }

    private final Runnable cameraTimeout=()->{
        if(active() && !ready && camera!=null)unavailable();
    };

    private void unavailable(){
        close();
        notice.setText("镜头暂不可用\n轻触重试，或退出后选择相册");
        android.graphics.drawable.Drawable icon=a.getDrawable(R.drawable.i_camera_off).mutate();
        icon.setTint(FROST);
        icon.setBounds(0,0,a.dp(30),a.dp(30));
        notice.setCompoundDrawablePadding(a.dp(12));
        notice.setCompoundDrawables(null,icon,null,null);
        notice.setOnClickListener(v->resumePreview());
        notice.setFocusable(true);
        notice.setBackgroundColor(INK);
        count.setText("镜头暂不可用");
        detail.setText("请检查相机权限，或关闭其他占用镜头的应用。");
    }

    void close(){
        generation++;
        a.main.removeCallbacks(tick);
        a.main.removeCallbacks(cameraTimeout);
        latestHint="";
        lastSample=lastStamp=0;
        if(snap!=null)enableCapture(false);
        Camera previous=camera;
        camera=null;
        if(previous!=null){
            try{previous.setErrorCallback(null);}catch(RuntimeException ignored){}
            try{previous.stopPreview();}catch(RuntimeException ignored){}
            try{previous.setPreviewTexture(null);}catch(Exception ignored){}
            try{previous.release();}catch(RuntimeException ignored){}
        }
        notice.setBackgroundColor(INK);
        detail.setText("让患处保持在框内，手机将约每 5 秒检查一帧。");
    }

    void end(){
        if(ended)return;
        ended=true;
        if(a.room==this)a.talk.stop();
        close();
        texture.setSurfaceTextureListener(null);
        stage.setKeepScreenOn(false);
        a.stage.removeView(stage);
        if(a.room!=this)return;
        a.room=null;
        if(a.isDestroyed() || a.isFinishing())return;
        a.appendVoiceDraft(words);
        words="";
        a.show(0);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){open(s);}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s){close();return true;}
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){}
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s){
        if(camera==null || !active() || s!=texture.getSurfaceTexture())return;
        lastStamp++;
        if(!ready){
            a.main.removeCallbacks(cameraTimeout);
            enableCapture(true);
            count.setText("手机离线  ·  正在取景");
            schedule(850);
        }
    }

    /** Subtle corner reticle with a moving line, respecting disabled OS animations. */
    private final class Finder extends View {
        private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mask=new Path(),corner=new Path();
        private final RectF box=new RectF();
        private LinearGradient beam;
        private long focusTime;
        Finder(){
            super(CameraRoom.this.a);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        float side(){return Math.min(getWidth(),getHeight())*.79f;}

        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            float size=side();
            if(size<=0)return;
            box.set((w-size)/2,(h-size)/2,(w+size)/2,(h+size)/2);
            float r=Math.min(a.dp(17),size*.12f),edge=Math.min(a.dp(38),size*.25f);
            mask.reset();
            mask.setFillType(Path.FillType.EVEN_ODD);
            mask.addRect(0,0,w,h,Path.Direction.CW);
            mask.addRoundRect(box,r,r,Path.Direction.CW);
            corner.reset();
            corner.moveTo(box.left,box.top+edge);
            corner.lineTo(box.left,box.top+r);
            corner.quadTo(box.left,box.top,box.left+r,box.top);
            corner.lineTo(box.left+edge,box.top);
            beam=new LinearGradient(box.left,0,box.right,0,
                new int[]{0x0075d7ff,0x9c77d6ff,0xe3c3f6ff,0x9c77d6ff,0x0075d7ff},
                null,Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas canvas){
            if(!ready || !active() || box.isEmpty())return;
            brush.setShader(null);
            brush.setStyle(Paint.Style.FILL);
            brush.setColor(0x49081d34);
            canvas.drawPath(mask,brush);
            brush.setStyle(Paint.Style.STROKE);
            brush.setStrokeCap(Paint.Cap.ROUND);
            brush.setStrokeWidth(Math.max(1,a.dp(2.5f)));
            long now=SystemClock.uptimeMillis();
            boolean animate=ValueAnimator.areAnimatorsEnabled();
            boolean focus=animate && now-focusTime<700;
            brush.setColor(focus?0xff83e9ff:0xf5eaf9ff);
            float cx=box.centerX(),cy=box.centerY();
            canvas.save();
            for(int i=0;i<4;i++){
                canvas.drawPath(corner,brush);
                canvas.rotate(90,cx,cy);
            }
            canvas.restore();
            if(focus){
                float pulse=(now-focusTime)/700f;
                brush.setColor(Color.argb((int)(225*(1-pulse)),143,222,255));
                brush.setStrokeWidth(Math.max(1,a.dp(1.3f)));
                canvas.drawCircle(cx,cy,a.dp(27-12*pulse),brush);
            }
            if(mode==1 && animate){
                float t=(float)Math.cos(now*Math.PI/2600);
                float y=cy+box.height()*.44f*t;
                brush.setShader(beam);
                brush.setStrokeWidth(a.dp(6));
                brush.setAlpha(45);
                canvas.drawLine(box.left,y,box.right,y,brush);
                brush.setAlpha(220);
                brush.setStrokeWidth(Math.max(1,a.dp(1.25f)));
                canvas.drawLine(box.left,y,box.right,y,brush);
            }
            if(animate && (mode==1 || focus))postInvalidateDelayed(33);
        }
    }
}
