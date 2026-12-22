package dev.ascii.engine.ai.inference;

import android.app.Activity;
import android.content.Intent;
import android.os.*;
import android.widget.*;
import java.io.*;

public final class ImportActivity extends Activity implements ModelStore.Job {
    private final CancellationSignal signal=new CancellationSignal();
    private volatile InputStream stream;
    private volatile boolean stopped;
    private TextView label;
    private Button action;
    private long size=-1, last;
    private boolean done;
    private File dir;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        dir=new File(getFilesDir(),"ai/models");
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40,100,40,40);
        label=new TextView(this);
        label.setText("Выберите один файл GGUF");
        label.setTextIsSelectable(true);
        action=new Button(this);
        action.setText("Отмена");
        action.setOnClickListener(v->{ if(done) finish(); else cancelImport(); });
        box.addView(label);
        box.addView(action);
        setContentView(box);
        if(state!=null){ complete("Импорт прерван. Повторите выбор файла."); return; }
        new Thread(()->{
            try { ModelStore.clean(dir); }
            catch(IOException e){ complete(e.getMessage()); return; }
            runOnUiThread(()->{
                if(stopped || isFinishing()) return;
                try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),71); }
                catch(android.content.ActivityNotFoundException e){ complete("Файловый менеджер недоступен"); }
            });
        }).start();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=71 || result!=RESULT_OK || data==null || data.getData()==null ||
                !"content".equals(data.getData().getScheme())) {finish();return;}
        new Thread(()->{
            try(android.content.res.AssetFileDescriptor fd=getContentResolver()
                    .openAssetFileDescriptor(data.getData(),"r",signal)){
                if(fd==null) throw new IOException("Нет доступа к файлу");
                size=fd.getLength();
                try(InputStream in=fd.createInputStream()){
                    stream=in;
                    progress(0);
                    complete(ModelStore.save(dir,in,size,this));
                } finally {stream=null;}
            }catch(Exception | LinkageError e){complete(stopped?"Импорт отменён":"Ошибка импорта: "+e.getMessage());}
        },"GGUF-import").start();
    }
    private void complete(String message){
        runOnUiThread(()->{done=true;label.setText(message);action.setEnabled(true);action.setText("Закрыть");});
    }
    private void cancelImport(){
        if(stopped)return;
        stopped=true;
        label.setText("Отмена…");
        action.setEnabled(false);
        new Thread(()->{
            signal.cancel();
            InputStream in=stream;
            if(in!=null)try{in.close();}catch(IOException ignored){}
            if(in!=null)try{NativeBridge.cancel(1);}catch(LinkageError ignored){}
            if(in==null)runOnUiThread(this::finish);
        }).start();
    }
    @Override protected void onDestroy(){if(!done)cancelImport();super.onDestroy();}
    public long space(File dir){return dir.getUsableSpace();}
    public void progress(long bytes)throws IOException{
        if(stopped)throw new InterruptedIOException();
        long now=SystemClock.elapsedRealtime();
        if(now-last<200)return;
        last=now;
        String msg=bytes<0?"Проверка SHA-256 и GGUF…":"Копирование: "+(bytes>>20)+" МиБ"+
                (size>0?" · "+(bytes*100/size)+"%":"");
        runOnUiThread(()->label.setText(msg));
    }
    public void validate(File file)throws IOException{
        progress(-1);
        long handle=NativeBridge.open();
        if(handle<=0)throw new IOException("Движок недоступен");
        try{
            if(NativeBridge.begin(handle,1)!=0 || NativeBridge.probe(handle,1,file.getPath())!=0)
                throw new IOException("Повреждённый или несовместимый GGUF");
        }finally{NativeBridge.close(handle);}
    }
}
