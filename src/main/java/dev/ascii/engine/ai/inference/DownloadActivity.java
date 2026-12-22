package dev.ascii.engine.ai.inference;
import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.*;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;

public final class DownloadActivity extends Activity {
    SharedPreferences prefs;
    LinearLayout box;
    EditText source,sha;
    TextView state;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Runnable tick=new Runnable(){public void run(){
        state.setText((DownloadService.status.isEmpty()?prefs.getString("status",""):DownloadService.status)
            +(prefs.contains("url")?"\nСохранено задание · "+(new File(getNoBackupFilesDir(),"model.part").length()>>20)+" МиБ":""));
        handler.postDelayed(this,500);
    }};
    void button(String text,Runnable task){
        Button b=new Button(this);b.setText(text);b.setOnClickListener(v->task.run());box.addView(b);
    }
    void note(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("transfer",0);
        ScrollView root=new ScrollView(this);box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(32,64,32,32);root.addView(box);setContentView(root);
        source=new EditText(this);source.setHint("HTTPS или автор/репозиторий");source.setSingleLine();box.addView(source);
        sha=new EditText(this);sha.setHint("SHA-256 · необязательно");sha.setSingleLine();box.addView(sha);
        button("Варианты Hugging Face",this::catalog);
        button("Скачать",this::start);
        button("Пауза",()->{if(DownloadService.running)command("pause");});
        button("Продолжить сохранённое задание",()->{if(prefs.contains("url"))command("go");});
        button("Отменить и удалить часть",()->command("cancel"));
        state=new TextView(this);state.setTextIsSelectable(true);box.addView(state);tick.run();
    }
    void command(String cmd){startForegroundService(new Intent(this,DownloadService.class).setAction(cmd));}
    void start(){
        if(DownloadService.running||prefs.contains("url")){note("Сначала завершите или отмените текущее задание");return;}
        String link=source.getText().toString().trim(),sum=sha.getText().toString().trim();
        try{Transfer.url(link);}catch(IOException e){note("Укажите HTTPS-ссылку");return;}
        if(!sum.isEmpty()&&!sum.matches("[a-fA-F0-9]{64}")){note("Неверный SHA-256");return;}
        new AlertDialog.Builder(this).setMessage((sum.isEmpty()?"Нет эталона SHA-256. Подлинность не подтверждена. ":"")+"Скачать GGUF через текущую сеть?")
            .setPositiveButton("Скачать",(d,w)->{
                if(prefs.contains("url")||DownloadService.running)return;
                File f=new File(getNoBackupFilesDir(),"model.part");
                if(f.exists()&&!f.delete()){note("Не удалось очистить файл");return;}
                if(prefs.edit().clear().putString("url",link).putString("sha",sum).commit())command("go");
            }).setNegativeButton("Отмена",null).show();
    }
    void catalog(){
        String repo=source.getText().toString().trim();
        if(!repo.matches("[a-zA-Z0-9][a-zA-Z0-9._-]*/[a-zA-Z0-9][a-zA-Z0-9._-]*")){note("Введите автор/репозиторий");return;}
        new Thread(()->{
            try{
                HttpURLConnection c=Transfer.open("https://huggingface.co/api/models/"+repo+"?blobs=true",0,"");
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                try(InputStream in=c.getInputStream()){
                    byte[] buf=new byte[8192];
                    for(int n;(n=in.read(buf))!=-1;){
                        if(data.size()+n>4194304)throw new IOException();
                        data.write(buf,0,n);
                    }
                }finally{c.disconnect();}
                JSONObject model=new JSONObject(data.toString("UTF-8"));
                String rev=model.getString("sha");
                if(!rev.matches("[0-9a-f]{40,64}"))throw new IOException();
                JSONArray files=model.getJSONArray("siblings");
                List<String> names=new ArrayList<>(),sums=new ArrayList<>();
                for(int j=0;j<files.length();j++){
                    JSONObject file=files.getJSONObject(j);
                    String name=file.getString("rfilename");
                    if(!name.toLowerCase(Locale.ROOT).endsWith(".gguf")||name.contains("..")||name.matches(".*-[0-9]{5}-of-[0-9]{5}\\.gguf"))continue;
                    names.add(name);
                    JSONObject lfs=file.optJSONObject("lfs");
                    sums.add(lfs==null?"":lfs.optString("sha256",""));
                }
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    if(names.isEmpty()){note("Нет одиночных GGUF");return;}
                    new AlertDialog.Builder(this).setTitle("Выберите GGUF").setItems(names.toArray(new String[0]),(d,k)->{
                        source.setText("https://huggingface.co/"+repo+"/resolve/"+rev+"/"+Uri.encode(names.get(k),"/"));
                        sha.setText(sums.get(k));
                    }).show();
                });
            }catch(Exception e){runOnUiThread(()->note("Не удалось получить список. Проверьте сеть и имя репозитория"));}
        }).start();
    }
    protected void onDestroy(){handler.removeCallbacks(tick);super.onDestroy();}
}
