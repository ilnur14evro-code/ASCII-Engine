package dev.ascii.engine.ai.inference;
import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;
import static dev.ascii.engine.ai.inference.InferenceService.*;

public final class ModelsActivity extends Activity implements ServiceConnection {
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final List<ModelInfo> models=new ArrayList<>();
    Messenger service, inbox;
    SharedPreferences prefs;
    LinearLayout list;
    boolean bound,ready,busy;
    String active,target,next,notice="Подключение…";
    long serial;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        setTitle("Модели ИИ");
        prefs=getSharedPreferences("ai.models",MODE_PRIVATE);
        ScrollView root=new ScrollView(this);
        list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(32,48,32,48);root.addView(list);setContentView(root);
        inbox=new Messenger(new Handler(getMainLooper(),this::receive));
        bound=bindService(new Intent(this,InferenceService.class),this,BIND_AUTO_CREATE);
        if(!bound)notice="Сервис недоступен";
        draw();
    }
    @Override protected void onResume(){super.onResume();scan();}
    void scan(){
        worker.execute(()->{
            File[] files=new File(getFilesDir(),"ai/models").listFiles(f->f.isFile()&&f.getName().matches("[a-f0-9]{64}"));
            List<ModelInfo> rows=new ArrayList<>();
            if(files!=null){Arrays.sort(files);for(File f:files)rows.add(new ModelInfo(f));}
            runOnUiThread(()->{if(!isDestroyed()){models.clear();models.addAll(rows);draw();}});
        });
    }
    public void onServiceConnected(ComponentName n,IBinder binder){service=new Messenger(binder);send(OPEN,null);}
    public void onServiceDisconnected(ComponentName n){
        service=null;ready=busy=false;active=next=null;notice="Связь с сервисом потеряна";draw();
    }
    void send(int op,String key){
        if(service==null)return;
        busy=true;target=key;notice="Выполнение…";
        Message msg=Message.obtain(null,op);msg.replyTo=inbox;
        msg.getData().putLong("requestId",++serial);
        msg.getData().putString("modelId",key);
        try{service.send(msg);}catch(RemoteException e){onServiceDisconnected(null);}
        if(op!=CLOSE)draw();
    }
    boolean receive(Message msg){
        if(isDestroyed()||msg.getData().getLong("requestId")!=serial)return true;
        busy=false;
        String status=msg.getData().getString("status");
        if(!"OK".equals(status)){
            next=null;notice="LOW_MEMORY".equals(status)?"Недостаточно памяти":"Ошибка: "+status;
            if("CONFLICT".equals(status))notice+=" · откройте экран заново";
        }else{
            notice="Готово";
            if(msg.what==OPEN)ready=true;
            if(msg.what==LOAD)active=target;
            if(msg.what==UNLOAD){
                active=null;
                if(next!=null){String k=next;next=null;send(LOAD,k);return true;}
            }
            if(msg.what==DELETE){
                SharedPreferences.Editor e=prefs.edit().remove(target+".alias").remove(target+".confirm");
                if(target.equals(prefs.getString("default","")))e.remove("default");
                e.apply();scan();
            }
        }
        draw();return true;
    }
    void label(String value){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(17);v.setPadding(0,20,0,10);list.addView(v);
    }
    void button(String text,boolean enabled,Runnable r){
        Button b=new Button(this);b.setText(text);b.setEnabled(enabled&&!busy);
        b.setOnClickListener(v->r.run());list.addView(b);
    }
    void confirm(String text,Runnable run){
        new AlertDialog.Builder(this).setMessage(text).setNegativeButton("Отмена",null)
            .setPositiveButton("Да",(d,w)->run.run()).show();
    }
    void draw(){
        list.removeAllViews();
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(mem);
        label("Модели ИИ · доступно "+(mem.availMem>>20)+" из "+(mem.totalMem>>20)+" МиБ"+
                (mem.lowMemory?" · мало памяти":"")+"\n"+notice);
        label("При закрытии экрана модель выгружается. Выбор по умолчанию сохраняется.");
        button("Скачать GGUF",true,()->startActivity(new Intent(this,DownloadActivity.class)));
        button("Импорт GGUF",true,()->startActivity(new Intent(this,ImportActivity.class)));
        button("Обновить",true,this::scan);
        if(models.isEmpty())label("Нет импортированных моделей");
        for(ModelInfo row:models){
            String key=row.file.getName();
            boolean current=key.equals(active),def=key.equals(prefs.getString("default",""));
            String title=prefs.getString(key+".alias",row.name);
            label((def?"★ ":"")+title+(current?" · загружена":"")+"\n"+row.arch+" · "+row.quant+
                " · "+row.file.length()+" байт · "+key.substring(0,10));
            button(current?"Выгрузить":active==null?"Загрузить":"Переключить",ready,()->{
                Runnable change=()->{
                    if(current)send(UNLOAD,key);
                    else if(active==null)send(LOAD,key);
                    else{next=key;send(UNLOAD,active);}
                };
                if(!current&&prefs.getBoolean(key+".confirm",true))confirm("Загрузить "+title+"?",change);
                else change.run();
            });
            button("По умолчанию",!def,()->{prefs.edit().putString("default",key).apply();draw();});
            button("Настройки модели",true,()->{
                LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
                EditText alias=new EditText(this);alias.setSingleLine();alias.setText(title);form.addView(alias);
                CheckBox ask=new CheckBox(this);ask.setText("Подтверждать загрузку");
                ask.setChecked(prefs.getBoolean(key+".confirm",true));form.addView(ask);
                new AlertDialog.Builder(this).setTitle(row.name).setView(form).setNegativeButton("Отмена",null)
                    .setPositiveButton("Сохранить",(d,w)->{
                        String value=alias.getText().toString().trim();
                        prefs.edit().putString(key+".alias",value.isEmpty()?row.name:value)
                            .putBoolean(key+".confirm",ask.isChecked()).apply();draw();
                    }).show();
            });
            button("Удалить",ready&&!current,()->confirm("Удалить "+title+"?",()->send(DELETE,key)));
        }
    }
    @Override protected void onDestroy(){
        if(service!=null)send(CLOSE,null);
        if(bound)unbindService(this);
        worker.shutdownNow();super.onDestroy();
    }
}
