package cn.dermai.app;

import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;

/** JVM checks for the cache, vector guards and unavailable photo path. No Android device needed. */
public final class VisionTest {
    private static int checks;
    private static final String SHA="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final byte[] GOOD={'a','b','c'};
    private static void check(boolean valid) {
        if(!valid)throw new AssertionError("Check "+(checks+1));
        checks++;
    }
    private static void reject(float[] vector)throws Exception{
        try{Vision.norm(vector);throw new AssertionError("Invalid embedding accepted");}
        catch(IOException expected){checks++;}
    }
    private static void cache(File f)throws Exception{
        for(byte[] bad:new byte[][]{{'a'},{'d','e','f'},{'a','b','c','d'}}){
            try{
                Vision.ensureModel(f,3,SHA,()->new ByteArrayInputStream(bad));
                throw new AssertionError("Invalid model accepted");
            }catch(IOException expected){checks++;}
            check(!f.exists()&&!new File(f.getPath()+".part").exists());
        }
        Vision.ensureModel(f,3,SHA,()->new ByteArrayInputStream(GOOD));
        check(Arrays.equals(Files.readAllBytes(f.toPath()),GOOD));
        Vision.ensureModel(f,3,SHA,()->{throw new AssertionError("Cache should be reused");});
        checks++;
        for(byte[] changed:new byte[][]{{'a'},{'a','c','b'}}){
            Files.write(f.toPath(),changed);
            Vision.ensureModel(f,3,SHA,()->new ByteArrayInputStream(GOOD));
            check(Arrays.equals(Files.readAllBytes(f.toPath()),GOOD));
        }
    }
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("clip-test-").toFile();
        File f=new File(dir,"test.onnx");
        try{cache(f);}
        finally{
            Files.deleteIfExists(new File(f.getPath()+".part").toPath());
            Files.deleteIfExists(f.toPath());
            Files.deleteIfExists(dir.toPath());
        }
        reject(null);reject(new float[511]);reject(new float[513]);reject(new float[512]);
        float[] vector=new float[512];
        vector[0]=3;vector[511]=4;
        check(Vision.norm(vector)==5);
        for(float v:new float[]{Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY}){
            vector[2]=v;
            reject(vector);
        }
        check(Vision.inspect(null,null).contains("照片无法读取"));
        Vision.release();Vision.release();
        System.out.println("PASS "+checks+" vision checks");
    }
}
