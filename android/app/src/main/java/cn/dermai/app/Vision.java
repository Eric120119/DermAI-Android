package cn.dermai.app;

import android.content.Context;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import java.io.*;
import java.nio.*;
import java.security.MessageDigest;
import java.util.concurrent.Callable;
import java.util.*;
import ai.onnxruntime.*;

final class Vision {
    private static final int SIDE=224, AREA=SIDE*SIDE, DIM=512;
    private static final String SHA="583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299";
    private static OrtSession session;
    private static OrtEnvironment env;
    private static float[][] prompts;
    static Bitmap read(Context c,Uri uri)throws Exception{
        if(!"content".equals(uri.getScheme()))throw new IOException();
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,o);}
        int max=Math.max(o.outWidth,o.outHeight);
        if(Math.min(o.outWidth,o.outHeight)<32||max>50000)throw new IOException();
        o.inSampleSize=1;while(max/o.inSampleSize>1720)o.inSampleSize*=2;
        o.inJustDecodeBounds=false;o.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap pic;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){pic=BitmapFactory.decodeStream(in,null,o);}
        if(pic==null)throw new IOException();
        int tag=1;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){tag=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);}catch(Exception ignored){}
        Matrix m=new Matrix();
        if(tag==2||tag==5||tag==7)m.postScale(-1,1);
        if(tag==4)m.postScale(1,-1);
        if(tag==3)m.postRotate(180);
        if(tag==6||tag==7)m.postRotate(90);
        if(tag==8||tag==5)m.postRotate(-90);
        if(!m.isIdentity()){
            Bitmap rotated=Bitmap.createBitmap(pic,0,0,pic.getWidth(),pic.getHeight(),m,true);
            if(rotated!=pic)pic.recycle();
            pic=rotated;
        }
        Bitmap result=shrink(pic,1120);
        if(result!=pic)pic.recycle();
        return result;
    }
    static Bitmap shrink(Bitmap b,int max){
        float s=(float)max/Math.max(b.getWidth(),b.getHeight());
        return s>=1?b:Bitmap.createScaledBitmap(b,Math.max(1,Math.round(s*b.getWidth())),Math.max(1,Math.round(s*b.getHeight())),true);
    }
    // Bound every read, including the copy from the APK. Only replace a cached file after verification.
    private static boolean verify(InputStream in,OutputStream out,long size,String expected)throws Exception{
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        byte[] buf=new byte[128*1024];
        int n;
        while((n=in.read(buf))!=-1){
            if(n==0||n>size)return false;
            size-=n;
            hash.update(buf,0,n);
            if(out!=null)out.write(buf,0,n);
        }
        StringBuilder actual=new StringBuilder();
        for(byte b:hash.digest())actual.append(String.format(Locale.ROOT,"%02x",b&255));
        return size==0&&expected.contentEquals(actual);
    }
    static void ensureModel(File file,long size,String expected,Callable<InputStream> asset)throws Exception{
        if(file.isFile()&&file.length()==size){
            try(InputStream in=new FileInputStream(file)){
                if(verify(in,null,size,expected))return;
            }
        }
        File tmp=new File(file.getPath()+".part");
        try{
            try(InputStream in=asset.call();FileOutputStream out=new FileOutputStream(tmp)){
                if(!verify(in,out,size,expected))throw new IOException("CLIP checksum");
                out.getFD().sync();
            }
            java.nio.file.Files.move(tmp.toPath(),file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        }finally{if(tmp.exists())tmp.delete();}
    }
    static synchronized void release(){
        if(session!=null)try{session.close();}catch(OrtException|RuntimeException|LinkageError ignored){}
        session=null;
        prompts=null;
    }
    private static void load(Context context)throws Exception{
        if(session!=null)return;
        prompts=new float[9][DIM];
        try(DataInputStream data=new DataInputStream(new BufferedInputStream(context.getAssets().open("prompts.bin")))){
            for(float[] v:prompts){
                for(int i=0;i<v.length;i++)v[i]=data.readFloat();
                norm(v);
            }
            if(data.read()!=-1)throw new IOException("CLIP prompt shape");
        }
        File file=new File(context.getNoBackupFilesDir(),"clip-583fd111.onnx");
        ensureModel(file,89117001L,SHA,()->context.getAssets().open("vision.onnx"));
        env=OrtEnvironment.getEnvironment();
        try(OrtSession.SessionOptions opts=new OrtSession.SessionOptions()){
            opts.setIntraOpNumThreads(2);opts.setInterOpNumThreads(1);
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            session=env.createSession(file.getAbsolutePath(),opts);
        }
    }
    static double norm(float[] vector)throws IOException{
        if(vector==null||vector.length!=DIM)throw new IOException("CLIP dimensions");
        double sum=0;
        for(float v:vector)sum+=(double)v*v;
        if(!Double.isFinite(sum)||sum<=0)throw new IOException("CLIP invalid vector");
        return Math.sqrt(sum);
    }
    private static String quality(Bitmap source){
        Bitmap small=shrink(source,180);
        try{
            int w=small.getWidth(),h=small.getHeight();
            int[] px=new int[w*h];
            small.getPixels(px,0,w,0,0,w,h);
            return Triage.photo(px,w,h);
        }finally{if(small!=source)small.recycle();}
    }
    private static double[] score(Bitmap source)throws Exception{
        int w=source.getWidth(),h=source.getHeight();
        double[] scores=new double[prompts.length];
        // Draw both crops directly at the network resolution. The caller retains the full photo.
        Bitmap input=Bitmap.createBitmap(SIDE,SIDE,Bitmap.Config.ARGB_8888);
        try{
            Canvas canvas=new Canvas(input);
            Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
            Rect dst=new Rect(0,0,SIDE,SIDE);
            int[] px=new int[AREA];
            FloatBuffer f=ByteBuffer.allocateDirect(AREA*3*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            for(float crop:new float[]{1f,.76f}){
                int d=Math.round(Math.min(w,h)*crop),x=(w-d)/2,y=(h-d)/2;
                input.eraseColor(Color.TRANSPARENT);
                canvas.drawBitmap(source,new Rect(x,y,x+d,y+d),dst,paint);
                input.getPixels(px,0,SIDE,0,0,SIDE,SIDE);
                f.clear();
                for(int i=0;i<AREA;i++){
                    int v=px[i];
                    f.put(i,(((v>>16)&255)/255f-.48145466f)/.26862954f);
                    f.put(AREA+i,(((v>>8)&255)/255f-.4578275f)/.26130258f);
                    f.put(2*AREA+i,((v&255)/255f-.40821073f)/.27577711f);
                }
                try(OnnxTensor tensor=OnnxTensor.createTensor(env,f,new long[]{1,3,SIDE,SIDE});
                    OrtSession.Result res=session.run(Collections.singletonMap("pixel_values",tensor))){
                    Object output=res.get(0).getValue();
                    if(!(output instanceof float[][])||((float[][])output).length!=1)
                        throw new IOException("CLIP output shape");
                    float[] emb=((float[][])output)[0];
                    double len=norm(emb);
                    for(int j=0;j<prompts.length;j++){
                        double dot=0;
                        for(int k=0;k<DIM;k++)dot+=(double)emb[k]*prompts[j][k];
                        scores[j]+=dot/(2*len);
                    }
                }
            }
            return scores;
        }finally{input.recycle();}
    }
    static synchronized String inspect(Context ctx,Bitmap source){
        if(source==null||source.isRecycled())return "画质检查 · 手机\n照片无法读取，请重新拍摄或选图。";
        try{
            String q=quality(source);
            if(!q.startsWith("画面有可见细节"))return "画质检查 · 手机\n"+q;
            load(ctx);
            double[] scores=score(source);
            int best=-1;double max=-1,second=-1;
            for(int j=0;j<prompts.length;j++){
                double dot=scores[j];if(dot>max){second=max;max=dot;best=j;}else second=Math.max(second,dot);
            }
            String hint;
            if(best<0||best>=6||max<.20||scores[6]>max-.003)hint="未辨认出清晰的犬猫患处。请用实拍近照，让患处对准画面中央。";
            else if(best>=4||max-second<.004)hint="照片里没有能可靠区分的皮肤线索。请拨开被毛补拍，或描述你看到的变化。";
            else hint="画面与「"+new String[]{"局部发红","毛发稀疏","皮屑或结痂","皮肤破损"}[best]+"」外观相似。请确认实际情况后告诉我，不能凭照片确定病因。";
            return "CLIP · 手机离线分析\n"+hint;
        }catch(Exception|LinkageError|OutOfMemoryError ex){
            android.util.Log.w("DermAI","Vision unavailable "+ex.getClass().getSimpleName());
            release();
            return "画质检查 · 模型未能运行\n本次未获得图像分析结果。可先描述症状，或在设置里运行离线自检。";
        }
    }
}
