package cn.dermai.app;

import android.content.Context;
import android.security.keystore.*;
import android.util.AtomicFile;
import org.json.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** No photos, audio, access code or location are persisted. */
final class Vault {
    private static final String ALIAS="cn.dermai.app.records.v1";
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private final AtomicFile archive;
    private SecretKey key()throws Exception {
        KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
        if(keys.containsAlias(ALIAS))return (SecretKey)keys.getKey(ALIAS,null);
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return gen.generateKey();
    }
    Vault(Context context){archive=new AtomicFile(new File(context.getNoBackupFilesDir(),"archive.bin"));}
    private Path path(String suffix){return new File(archive.getBaseFile().getPath()+suffix).toPath();}
    private boolean absent(String suffix){
        // An inaccessible path must not be reported as empty or successfully erased.
        return Files.notExists(path(suffix),LinkOption.NOFOLLOW_LINKS);
    }
    JSONObject load()throws Exception{
        return queue.submit(()->{
            // AtomicFile.openRead() recovers a legacy .bak even if the base file is missing.
            if(absent("")&&absent(".bak"))return new JSONObject();
            byte[] b=archive.readFully();
            if(!absent(".bak"))throw new IOException("Archive recovery incomplete");
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,b,0,12));
            return new JSONObject(new String(c.doFinal(b,12,b.length-12),UTF_8));
        }).get();
    }
    /** Ordered after pending writes. Both callbacks run on the archive queue. */
    void clear(Runnable success,Runnable error){
        queue.execute(()->{
            boolean erased;
            try{
                // Older AtomicFile implementations do not know the .new staging file.
                Files.deleteIfExists(path(".new"));
                archive.delete();
                erased=absent("")&&absent(".bak")&&absent(".new");
            }catch(IOException|RuntimeException ignored){erased=false;}
            (erased?success:error).run();
        });
    }
    void save(JSONObject records,Runnable error){
        String snapshot=records.toString();
        queue.execute(()->{
            FileOutputStream out=null;
            try{
                Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
                byte[] bytes=c.doFinal(snapshot.getBytes(UTF_8));out=archive.startWrite();
                out.write(c.getIV());out.write(bytes);archive.finishWrite(out);
            }catch(Exception e){if(out!=null)archive.failWrite(out);error.run();}
        });
    }
}
