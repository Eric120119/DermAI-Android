package cn.dermai.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Native, time-based light field. Static layers are rasterized once per size. */
final class Orb extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path path=new Path();
    private Bitmap plate;
    private float scale;
    private final RectF orbit=new RectF(-115,-26,115,26);
    Orb(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
    private void paint(int color,float w) {
        p.setShader(null);p.setStyle(w==0?Paint.Style.FILL:Paint.Style.STROKE);
        p.setStrokeWidth(w);p.setColor(color);
    }
    private void glow(Canvas c,float x,float y,float radius,int color) {
        paint(Color.WHITE,0);
        p.setShader(new RadialGradient(x,y,radius,color,color&0xffffff,Shader.TileMode.CLAMP));
        c.drawCircle(x,y,radius,p);
    }
    private void star(Canvas c,float x,float y,float r,int color) {
        paint(color,0);path.reset();
        path.moveTo(x,y-r);path.quadTo(x+.14f*r,y-.13f*r,x+r,y);
        path.quadTo(x+.14f*r,y+.13f*r,x,y+r);path.quadTo(x-.14f*r,y+.13f*r,x-r,y);
        path.quadTo(x-.14f*r,y-.13f*r,x,y-r);c.drawPath(path,p);
    }
    private void build(){
        int w=getWidth(),h=getHeight();
        scale=Math.min(w/318f,h/214f);
        plate=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(plate);
        c.translate(w/2f,h/2f-4*scale);c.scale(scale,scale);
        c.save();c.scale(1,.72f);glow(c,-30,0,134,0x6630D6FF);glow(c,32,8,121,0x553A66FF);c.restore();
        c.save();c.translate(0,91);c.scale(1,.105f);
        glow(c,0,0,67,0x653F85FA);c.restore();
        for(int i=0;i<60;i++) {
            double a=i*2.39996;float r=92+(i*39%58);
            paint(0x6676B7FF,0); c.drawCircle(r*(float)Math.cos(a),.53f*r*(float)Math.sin(a),i%7==0?1.4f:.65f,p);
        }
        for(int angle:new int[]{-18,20}){
            c.save();c.rotate(angle);paint(0x5266AEFF,.75f);c.drawOval(orbit,p);c.restore();
        }
        paint(Color.WHITE,0);
        p.setShader(new LinearGradient(-54,-64,44,67,new int[]{0xffedffff,0xff65eaff,0xff438bff,0xff5755f5,0xff9c88ff,0xffd0e8ff},null,Shader.TileMode.CLAMP));
        c.drawCircle(0,0,75,p);
        path.reset();path.addCircle(0,0,75,Path.Direction.CW);c.save();c.clipPath(path);
        glow(c,24,-5,58,0xAA293CEC);glow(c,-34,-34,48,0xB4DDFFFF);
        glow(c,-15,56,39,0xA899DCFF);
        paint(Color.WHITE,0);
        p.setShader(new RadialGradient(0,0,75,new int[]{0x00FFFFFF,0x16FFFFFF,0xA4FFFFFF,0x5AFFFFFF},new float[]{0,.78f,.968f,1},Shader.TileMode.CLAMP));
        c.drawCircle(0,0,75,p);c.restore();
        paint(0x99688AFF,1.25f);c.drawCircle(0,0,75,p);
        paint(0xBAFFFFFF,1.6f);c.drawArc(-73,-73,73,73,188,105,false,p);
        paint(0x9DFFFFFF,1.1f);c.drawArc(-73,-73,73,73,30,81,false,p);
        glow(c,-35,-54,17,0xffffffff);star(c,-36,-54,4,Color.WHITE);
        star(c,95,-56,8,0xff6898ff);star(c,109,-65,3,0xff9bc6ff);
        star(c,-106,-32,5.5f,0xff6abaff);star(c,-89,52,3.4f,0xff82aaff);
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){plate=null;}
    @Override protected void onDraw(Canvas c) {
        if(getWidth()<1||getHeight()<1)return;
        if(plate==null)build();
        boolean animate=ValueAnimator.areAnimatorsEnabled()&&hasWindowFocus()&&isShown();
        float t=animate?(SystemClock.uptimeMillis()%120000)*.00104719755f:1;
        c.save();c.translate(0,(float)Math.sin(t)*2*scale);
        c.drawBitmap(plate,0,0,null);
        c.translate(getWidth()/2f,getHeight()/2f-4*scale);c.scale(scale,scale);
        c.save();path.reset();path.addCircle(0,0,73.7f,Path.Direction.CW);c.clipPath(path);
        for(int layer=0;layer<2;layer++){
            for(int i=0;i<25;i++){
                float f=i/24f;int a=i==0||i==24?184:54;
                paint(Color.argb(a,255,255,255),i==0?.85f:.44f);
                path.reset();
                for(int x=-75;x<=75;x+=2){
                    double z=x/75d;
                    float y=(float)(Math.sin(z*3.24+t*.5+f*2.8+layer*2.7)*(13+12*f)
                        + Math.sin(z*1.6-t+layer*3.5)*11 + (f-.5)*32 +layer*6);
                    if(x==-75)path.moveTo(x,y);else path.lineTo(x,y);
                }
                c.drawPath(path,p);
            }
        }
        c.restore();
        c.rotate(-18);paint(0xBFFFFFFF,.8f);c.drawArc(orbit,0,180,false,p);
        for(int k=0;k<2;k++){
            float x=(float)Math.cos(t*.5+k*Math.PI)*115,y=(float)Math.sin(t*.5+k*Math.PI)*26;
            if(y<0&&Math.abs(x)<77)continue;
            glow(c,x,y,10,0x98327EFF);paint(Color.WHITE,0);c.drawCircle(x,y,2.4f,p);
        }
        c.restore();if(animate)postInvalidateDelayed(40);
    }
}
