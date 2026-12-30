package studio.luma.album;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.function.IntConsumer;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class UpdateFeed {
    private static final String ORIGIN="https://luma.muxicreator.cn";
    private static final int MAX_FEED=32768;
    record Release(int code,String name,long bytes,String sha256,String notes) {
        boolean newerThan(long current) { return code>current; }
        String path() { return "/releases/Luma-"+name+"-release.apk"; }
    }

    static Release parse(String json) throws JSONException {
        JSONObject data=new JSONObject(json);
        String name=data.getString("versionName");
        String hash=data.getString("sha256");
        String notes=data.optString("notes","").trim();
        long code=Long.parseLong(data.getString("versionCode"));
        long bytes=Long.parseLong(data.getString("size"));
        if(code<1 || code>Integer.MAX_VALUE || bytes<=0 || bytes>512L*1024*1024
                || !name.matches("[0-9]{1,9}(\\.[0-9]{1,9}){2}")
                || !hash.matches("[a-f0-9]{64}") || notes.length()>3000)
            throw new JSONException("Invalid release");
        return new Release((int)code,name,bytes,hash,notes);
    }

    private static HttpsURLConnection open(String path) throws IOException {
        HttpsURLConnection connection=(HttpsURLConnection)new URL(ORIGIN+path).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept-Encoding","identity");
        return connection;
    }

    static Release latest() throws IOException,JSONException {
        HttpsURLConnection connection=open("/latest.json");
        try {
            if(connection.getResponseCode()!=200)throw new IOException("Feed unavailable");
            try(InputStream input=connection.getInputStream()) {
                ByteArrayOutputStream body=new ByteArrayOutputStream();
                byte[] buffer=new byte[4096];
                for(int n;(n=input.read(buffer))!=-1;) {
                    if(body.size()+n>MAX_FEED)throw new IOException("Oversize feed");
                    body.write(buffer,0,n);
                }
                return parse(body.toString(StandardCharsets.UTF_8.name()));
            }
        } finally { connection.disconnect(); }
    }

    static File download(Context context,Release release,IntConsumer progress) throws Exception {
        File folder=new File(context.getCacheDir(),"updates");
        if(!folder.isDirectory() && !folder.mkdirs())throw new IOException("Update cache unavailable");
        File temp=File.createTempFile("download-",".apk",folder);
        HttpsURLConnection connection=open(release.path());
        try {
            if(connection.getResponseCode()!=200)throw new IOException("APK unavailable");
            try(InputStream in=connection.getInputStream(); OutputStream out=new FileOutputStream(temp)) {
                copyVerified(in,out,release,progress);
            }
            verifyPackage(context,temp,release);
            File apk=new File(folder,"Luma-"+release.code+".apk");
            if(Thread.currentThread().isInterrupted() || !temp.renameTo(apk))throw new IOException();
            return apk;
        } finally {
            connection.disconnect();
            temp.delete();
        }
    }

    static void copyVerified(InputStream input,OutputStream output,Release release,IntConsumer progress)
            throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        byte[] buffer=new byte[65536];
        long total=0;
        int percent=-1;
        for(int n;(n=input.read(buffer))!=-1;) {
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            total+=n;
            if(total>release.bytes)throw new SecurityException("Unexpected APK length");
            digest.update(buffer,0,n);
            output.write(buffer,0,n);
            int next=(int)(total*100/release.bytes);
            if(next!=percent)progress.accept(percent=next);
        }
        StringBuilder hex=new StringBuilder();
        for(byte b:digest.digest())hex.append(Integer.toHexString(0x100 | (b&255)),1,3);
        if(total!=release.bytes || !release.sha256.contentEquals(hex))
            throw new SecurityException("Incomplete or corrupt APK");
    }

    static PackageInfo installed(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(),
                PackageManager.GET_SIGNING_CERTIFICATES);
        } catch(PackageManager.NameNotFoundException impossible) { throw new IllegalStateException(impossible); }
    }

    static void verifyPackage(Context context,File apk,Release release) {
        PackageInfo current=installed(context);
        PackageInfo next=context.getPackageManager().getPackageArchiveInfo(apk.getPath(),
            PackageManager.GET_SIGNING_CERTIFICATES);
        if(next==null || !current.packageName.equals(next.packageName)
                || next.getLongVersionCode()!=release.code || !release.name.equals(next.versionName)
                || !release.newerThan(current.getLongVersionCode()) || next.signingInfo==null
                || !Arrays.equals(current.signingInfo.getApkContentsSigners(),next.signingInfo.getApkContentsSigners()))
            throw new SecurityException("Incompatible APK");
    }
}
