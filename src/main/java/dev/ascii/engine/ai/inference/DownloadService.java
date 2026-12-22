package dev.ascii.engine.ai.inference;
import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.util.*;

public final class DownloadService extends Service implements ModelStore.Job {
    static volatile boolean running;
    static volatile String status="";
    volatile String stop="";
    SharedPreferences prefs;
    File part;
    public IBinder onBind(Intent i){return null;}
    public int onStartCommand(Intent intent,int flags,int id){
        prefs=getSharedPreferences("transfer",0);
        part=new File(getNoBackupFilesDir(),"model.part");
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("models","Загрузка моделей",NotificationManager.IMPORTANCE_LOW));
        startForeground(701,new Notification.Builder(this,"models").setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("ASCII Engine · GGUF").setContentText("Открыть управление загрузкой")
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,DownloadActivity.class),PendingIntent.FLAG_IMMUTABLE)).build());
        String cmd=intent.getAction();
        if(running){if(!"go".equals(cmd))stop=cmd;return START_NOT_STICKY;}
        running=true;stop="cancel".equals(cmd)?"cancel":"";
        new Thread(()->{
            String result;
            try{result=runTransfer();}
            catch(Exception|LinkageError e){result=e instanceof IOException?"Загрузка прервана: "+e.getMessage():"Ошибка загрузки или GGUF";}
            if("cancel".equals(stop)){
                if(!part.exists()||part.delete()){prefs.edit().clear().commit();result="Загрузка отменена";}
                else result="Не удалось удалить временный файл";
            }else if("pause".equals(stop))result="Пауза";
            status=result;
            prefs.edit().putString("status",result).commit();
            new Handler(getMainLooper()).post(()->{running=false;stopForeground(true);stopSelf();});
        }).start();
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int startId,int type){stop="pause";stopSelf();}
    public long space(File f){return f.getUsableSpace();}
    public void progress(long n)throws IOException{if(!stop.isEmpty())throw new InterruptedIOException();}
    public void validate(File f)throws IOException{
        long handle=NativeBridge.open();
        if(handle<=0)throw new IOException("JNI недоступен");
        try{
            if(NativeBridge.begin(handle,1)!=0 || NativeBridge.probe(handle,1,f.getPath())!=0)
                throw new IOException("Несовместимый GGUF");
        }finally{NativeBridge.close(handle);}
    }
    String runTransfer()throws IOException{
        progress(0);
        String expected=prefs.getString("sha","");
        String tag=prefs.getString("etag","");
        long offset=part.length();
        if(tag.isEmpty()&&expected.isEmpty())offset=0;
        if(!prefs.getBoolean("complete",false)||!part.exists()){
            status="Подключение…";
            HttpURLConnection c=Transfer.open(prefs.getString("url",""),offset,tag);
            try{
                boolean append=c.getResponseCode()==206;
                long length=c.getContentLengthLong();
                long total=append?Transfer.total(c.getHeaderField("Content-Range"),offset,length):length;
                if(!append)offset=0;
                String newTag=c.getHeaderField("ETag");
                if(newTag==null||newTag.startsWith("W/"))newTag="";
                if(append&&!tag.isEmpty()&&!tag.equals(newTag))throw new IOException("Файл изменился. Отмените задание");
                if(total>ModelStore.LIMIT || total-offset>part.getParentFile().getUsableSpace()-ModelStore.RESERVE)
                    throw new IOException("Недостаточно места или превышен лимит 32 ГиБ");
                try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(part,append)){
                    if(!prefs.edit().putString("etag",newTag).commit())throw new IOException("Ошибка записи состояния");
                    byte[] buf=new byte[262144];
                    long next=0;
                    for(int n;(n=in.read(buf))!=-1;){
                        progress(offset);
                        if(offset+n>ModelStore.LIMIT||total>=0&&offset+n>total||part.getParentFile().getUsableSpace()<ModelStore.RESERVE+n)
                            throw new IOException("Проверьте размер и свободное место");
                        out.write(buf,0,n);offset+=n;
                        if(offset>=next){
                            status="Получено "+(offset>>20)+" МиБ"+(total>0?" · "+offset*100/total+"%":"");
                            next=offset+1048576;
                        }
                    }
                    out.getFD().sync();
                    if(total>=0&&offset!=total)throw new IOException("Неполный ответ");
                }
                prefs.edit().putBoolean("complete",true).commit();
            }finally{c.disconnect();}
        }
        status="Проверка SHA-256 и GGUF…";
        StringBuilder hash=new StringBuilder();
        for(byte b:ModelStore.hash(part,this))hash.append(String.format(Locale.ROOT,"%02x",b&255));
        try{Transfer.verify(expected,hash.toString());}
        catch(IOException e){prefs.edit().remove("complete").remove("etag").commit();if(!part.delete())throw new IOException("Удалите повреждённый файл");throw e;}
        validate(part);progress(0);
        File dir=new File(getFilesDir(),"ai/models");
        if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())throw new IOException("Каталог недоступен");
        File dest=new File(dir,hash.toString());
        if(!part.renameTo(dest))throw new IOException("Ошибка установки");
        prefs.edit().clear().commit();
        return (expected.isEmpty()?"Установлено без эталона. Подлинность не подтверждена. ":"SHA-256 совпадает. ")+hash;
    }
}
