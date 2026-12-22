package dev.ascii.engine.ai.inference;

import android.app.*;
import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.regex.*;
import static dev.ascii.engine.ai.inference.InferenceService.*;

public final class ChatActivity extends Activity {
    static final class Session implements ServiceConnection {
        final Context app;
        final int[] settings;
        final SQLiteDatabase db;
        final Messenger inbox=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
        ChatActivity screen;
        Messenger service;
        boolean toolCall,toolEos;
        dev.ascii.engine.ai.tools.ToolRegistry tools;
        void bindTools(){ tools=dev.ascii.engine.ai.tools.ToolRegistry.project(app.getFilesDir().toPath().resolve("ASCIIEngine/projects"),project,this::approve); }
        android.text.SpannableString highlight(String details){
            android.text.SpannableString s=new android.text.SpannableString(details);
            java.util.regex.Matcher lines=java.util.regex.Pattern.compile("(?m)^[+-] .*").matcher(details);
            while(lines.find())s.setSpan(new android.text.style.ForegroundColorSpan(
                details.charAt(lines.start())=='+'?0xff29994c:0xffdd4343),lines.start(),lines.end(),33);
            return s;
        }
        boolean approve(String details)throws Exception{
            java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.atomic.AtomicBoolean yes=new java.util.concurrent.atomic.AtomicBoolean();
            new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                ChatActivity owner=screen;
                if(owner==null||owner.isFinishing()||owner.isDestroyed()||stopping||!busy){latch.countDown();return;}
                android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(owner)
                    .setTitle("Изменить проект?").setMessage(highlight(details))
                    .setNegativeButton("Отмена",null)
                    .setPositiveButton("Разрешить один раз",(d,i)->yes.set(screen==owner&&!stopping&&busy))
                    .create();
                dialog.setOnDismissListener(d->latch.countDown());
                dialog.show();
                dialog.getButton(-1).postDelayed(()->{if(dialog.isShowing())dialog.dismiss();},59000);
            });
            return latch.await(60,java.util.concurrent.TimeUnit.SECONDS)&&yes.get();
        }
        String project,model="",question="",note="Подключение…",draft="";
        StringBuilder answer=new StringBuilder();
        long chat,serial;
        boolean bound,ready,busy,stopping;
        Session(Context app,String project){
            this.app=app;settings=GenerationDialog.current(app);this.project=project;bindTools();
            db=app.openOrCreateDatabase("assistant.db",0,null);
            db.execSQL("CREATE TABLE IF NOT EXISTS chats(id INTEGER PRIMARY KEY AUTOINCREMENT,project TEXT,title TEXT)");
            db.execSQL("CREATE TABLE IF NOT EXISTS turns(id INTEGER PRIMARY KEY,chat INTEGER,role TEXT,body TEXT)");
            db.execSQL("CREATE INDEX IF NOT EXISTS turns_chat ON turns(chat,id)");
            selectProject(project);
            bound=app.bindService(new Intent(app,InferenceService.class),this,BIND_AUTO_CREATE);
            if(!bound)note="Сервис недоступен";
        }
        void selectProject(String name){
            project=name;bindTools();draft="";
            chat=app.getSharedPreferences("chat.selection",0).getLong(name,0);
            try(Cursor c=db.rawQuery("SELECT id FROM chats WHERE project=? ORDER BY (id=?) DESC,id DESC LIMIT 1",
                    new String[]{name,String.valueOf(chat)})){chat=c.moveToFirst()?c.getLong(0):0;}
        }
        void select(long id){
            chat=id;draft="";
            app.getSharedPreferences("chat.selection",0).edit().putLong(project,id).apply();
        }
        void create(){
            ContentValues row=new ContentValues();row.put("project",project);row.put("title","Новый диалог");
            select(db.insertOrThrow("chats",null,row));
        }
        void remove(){
            db.beginTransaction();
            try{
                String[] args={String.valueOf(chat)};
                db.delete("turns","chat=?",args);db.delete("chats","id=?",args);
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            selectProject(project);
        }
        void save(String role,String body){
            if(body.isEmpty())return;
            ContentValues row=new ContentValues();row.put("chat",chat);row.put("role",role);row.put("body",body);
            db.insertOrThrow("turns",null,row);
        }
        void draw(){if(screen!=null)screen.refresh();}
        public void onServiceConnected(ComponentName n,IBinder b){service=new Messenger(b);send(OPEN);}
        public void onServiceDisconnected(ComponentName n){
            service=null;ready=false;model="";
            if(db.isOpen())finishTurn("Соединение потеряно");
        }
        void send(int op){
            if(service==null)return;
            Message m=Message.obtain(null,op);m.replyTo=inbox;m.arg1=settings[6];if(op==LOAD)m.getData().putIntArray("generation",settings);
            m.getData().putLong("requestId",op==CANCEL?serial:++serial);
            if(op==LOAD)m.getData().putString("modelId",model);
            if(op==GENERATE){
                m.getData().putBoolean("toolCall",toolCall);
                m.getData().putString("prompt",toolCall?
                    "Return exactly one JSON tool call with id, name, arguments. Use id "+serial+
                    " as a string. String args; page/start/count from 1, root path is dot. Use get_file_info sha256. apply_patch line=1-based or 0 for unique fragment, before=exact source, text=replacement. undo_patch reverts latest patch. Encode LF %0A, quotes %22, backslash %5C, percent %25 in text and before. Available: "+tools.schemas()+"\nTask: "+question.substring(6):question);
            }
            try{service.send(m);}catch(RemoteException e){onServiceDisconnected(null);}
        }
        void start(String key,String text,boolean retry){
            if(!ready||busy)return;
            if(chat==0)create();
            if(!retry){
                save("Вы",text);draft="";
                db.execSQL("UPDATE chats SET title=substr(?,1,40) WHERE id=? AND title='Новый диалог'",new Object[]{text,chat});
            }
            toolCall=text.startsWith("/tool ");toolEos=false;
            question=text;busy=true;stopping=false;answer.setLength(0);
            boolean loaded=key.equals(model);
            model=key;note=loaded?"Генерация…":"Загрузка модели…";
            send(loaded?GENERATE:LOAD);draw();
        }
        void finishTurn(String status){
            save("Ассистент",answer.toString());answer.setLength(0);busy=stopping=false;note=status;draw();
        }
        boolean receive(Message m){
            Bundle d=m.getData();
            if(!db.isOpen()||d.getLong("requestId")!=serial)return true;
            if(m.what==CHUNK){
                answer.append(d.getString("text",""));
                if(screen!=null)screen.schedule();
                return true;
            }
            if(m.what==METRICS){
                toolEos="EOS".equals(d.getString("reason"));
                note=String.format(Locale.getDefault(),"%d токенов · %.1f ток/с",d.getInt("tokens"),d.getDouble("tokensPerSecond"));
                return true;
            }
            String status=d.getString("status","");
            if(!"OK".equals(status)||stopping){
                if(m.what==LOAD)model="";
                finishTurn(stopping?"Остановлено":(m.what==LOAD?"Загрузка: ":"Генерация: ")+status);
            }else if(m.what==OPEN){ready=true;note="Готово";draw();}
            else if(m.what==LOAD){note="Генерация…";send(GENERATE);draw();}
            else if(m.what==GENERATE){
                if(toolCall){
                    String raw=answer.toString();answer.setLength(0);
                    if(!stopping&&toolEos){
                        dev.ascii.engine.ai.tools.ToolRegistry current=tools;
                        new Thread(()->{
                            dev.ascii.engine.ai.tools.ToolRegistry.Result result=current.json(raw);
                            new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                                if(!db.isOpen()||current!=tools)return;
                                if(!stopping)answer.append(result.status).append(": ").append(result.data);
                                finishTurn(stopping?"Остановлено":"Инструмент: "+result.status);
                            });
                        },"project-read").start();
                        return true;
                    }else answer.append("Незавершённый вызов отклонён");
                }
                finishTurn(note);
            }
            return true;
        }
        void close(){
            if(busy){send(CANCEL);save("Ассистент",answer.toString());}
            send(CLOSE);
            if(bound)app.unbindService(this);
            db.close();
        }
    }

    Session s;
    LinearLayout history,live;
    ScrollView scroll;
    EditText input;
    TextView info;
    Button projects,chats,add,remove,send,retry,stop;
    String last="";
    final Runnable update=()->{live.removeAllViews();render(live,s.answer.toString());bottom();};
    void schedule(){if(!scheduled){scheduled=true;live.postDelayed(redraw,80);}}
    boolean scheduled;
    final Runnable redraw=()->{scheduled=false;update.run();};
    void bottom(){scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    Button button(LinearLayout row,String name,Runnable action){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setOnClickListener(v->action.run());row.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;
    }
    TextView label(LinearLayout box,CharSequence value){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(16);t.setTextIsSelectable(true);t.setPadding(10,8,10,8);box.addView(t);return t;
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        s=(Session)getLastNonConfigurationInstance();
        if(s==null)s=new Session(getApplicationContext(),state==null?getIntent().getStringExtra("project"):state.getString("project",""));
        s.screen=this;
        LinearLayout root=column();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        int gap=Math.round(8*getResources().getDisplayMetrics().density);
        root.setPadding(gap,gap,gap,gap);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view,insets)->{
                android.graphics.Insets edges=insets.getInsets(WindowInsets.Type.systemBars()
                    |WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                view.setPadding(gap+edges.left,gap+edges.top,gap+edges.right,gap+edges.bottom);
                return insets;
            });
        }
        setContentView(root);root.requestApplyInsets();
        LinearLayout top=new LinearLayout(this);root.addView(top);
        projects=button(top,"Проект",this::chooseProject);
        chats=button(top,"Диалоги",this::chooseChat);
        add=button(top,"Новый",()->{s.create();refresh();});
        remove=button(top,"Удалить",()->new AlertDialog.Builder(this).setMessage("Удалить диалог и всю его историю?")
            .setPositiveButton("Удалить",(d,k)->{s.remove();refresh();}).setNegativeButton("Отмена",null).show());
        info=label(root,"");info.setMaxLines(2);
        scroll=new ScrollView(this);history=column();live=column();scroll.addView(history);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        input=new EditText(this);input.setHint("Сообщение");input.setMaxLines(3);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8192)});root.addView(input);
        LinearLayout actions=new LinearLayout(this);root.addView(actions);
        send=button(actions,"Отправить",()->submit(false));
        retry=button(actions,"Повторить",()->submit(true));
        stop=button(actions,"Стоп",()->{s.stopping=true;s.send(CANCEL);stop.setEnabled(false);});
        refresh();
        if(state!=null)input.setText(state.getString("draft",""));
        else{
            SharedPreferences pending=getSharedPreferences("chat.pending",0);
            String key=s.project+":"+s.chat;
            if(pending.contains(key)){
                input.setText(pending.getString(key,""));pending.edit().remove(key).apply();
            }
        }
    }
    void chooseProject(){
        ArrayList<String> ids=new ArrayList<>(getIntent().getStringArrayListExtra("projects"));
        ids.add(0,"Без проекта");
        new AlertDialog.Builder(this).setTitle("Привязка диалогов").setItems(ids.toArray(new String[0]),(d,k)->{
            s.selectProject(k==0?"":ids.get(k));input.setText("");refresh();
        }).show();
    }
    void chooseChat(){
        List<Long> ids=new ArrayList<>();List<String> names=new ArrayList<>();
        try(Cursor c=s.db.rawQuery("SELECT id,title FROM chats WHERE project=? ORDER BY id DESC",new String[]{s.project})){
            while(c.moveToNext()){ids.add(c.getLong(0));names.add("#"+c.getLong(0)+" · "+c.getString(1));}
        }
        new AlertDialog.Builder(this).setTitle(ids.isEmpty()?"Диалогов пока нет":"Диалоги").setItems(names.toArray(new String[0]),(d,k)->{
            s.select(ids.get(k));input.setText("");refresh();
        }).show();
    }
    void chooseModel(boolean again){
        java.io.File folder=new java.io.File(getFilesDir(),"ai/models");
        java.io.File[] files=folder.listFiles(f->f.isFile()&&f.getName().matches("[a-f0-9]{64}"));
        if(files==null||files.length==0){
            new AlertDialog.Builder(this).setTitle("Модель не установлена")
              .setMessage("Для локального ответа нужен файл GGUF. Черновик сохранится при переходе в настройки.")
              .setPositiveButton("Установить модель",(d,k)->{
                  getSharedPreferences("chat.pending",0).edit().putString(s.project+":"+s.chat,input.getText().toString()).apply();
                  startActivity(new Intent(this,ModelsActivity.class));finish();
              }).setNegativeButton("Отмена",null).show();
            return;
        }
        SharedPreferences prefs=getSharedPreferences("ai.models",0);
        new Thread(()->{
            String[] names=new String[files.length];
            for(int i=0;i<files.length;i++){
                String key=files[i].getName();
                names[i]=prefs.getString(key+".alias",new ModelInfo(files[i]).name)+" · "+key.substring(0,8);
            }
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing()||s.busy)return;
                new AlertDialog.Builder(this).setTitle("Модель по умолчанию").setItems(names,(d,i)->{
                    prefs.edit().putString("default",files[i].getName()).apply();
                    submit(again);
                }).setNegativeButton("Отмена",null).show();
            });
        }).start();
    }
    void submit(boolean again){
        String question=again?last:input.getText().toString();
        if(question.trim().isEmpty())return;
        SharedPreferences prefs=getSharedPreferences("ai.models",0);
        String key=prefs.getString("default","");
        if(!key.matches("[a-f0-9]{64}")||!new java.io.File(getFilesDir(),"ai/models/"+key).isFile()){
            chooseModel(again);return;
        }
        Runnable go=()->{if(!again)input.setText("");s.start(key,question,again);};
        if(!key.equals(s.model)&&prefs.getBoolean(key+".confirm",true))
            new AlertDialog.Builder(this).setMessage("Загрузить модель по умолчанию?").setPositiveButton("Загрузить",(d,k)->go.run()).setNegativeButton("Отмена",null).show();
        else go.run();
    }
    void refresh(){
        live.removeCallbacks(redraw);scheduled=false;
        history.removeAllViews();last="";
        info.setText("ИИ-ассистент · "+(s.project.isEmpty()?"Без проекта":s.project)+" · №"+s.chat+"\n"+s.note);
        try(Cursor c=s.db.rawQuery("SELECT role,body FROM turns WHERE chat=? ORDER BY id",new String[]{String.valueOf(s.chat)})){
            while(c.moveToNext()){
                String role=c.getString(0),body=c.getString(1);
                label(history,role).setTypeface(Typeface.DEFAULT_BOLD);
                if(role.equals("Вы")){last=body;label(history,body);}else render(history,body);
            }
        }
        history.addView(live);update.run();
        for(Button b:new Button[]{projects,chats,add,remove})b.setEnabled(!s.busy);
        remove.setEnabled(!s.busy&&s.chat!=0);
        send.setEnabled(s.ready&&!s.busy);retry.setEnabled(send.isEnabled()&&!last.isEmpty());
        stop.setEnabled(s.busy&&!s.stopping);
    }
    void render(LinearLayout box,String md){
        ChatMarkup.parse(md,(part,code)->{
            if(!code){
                String html=TextUtils.htmlEncode(part).replaceAll("(?m)^#{1,6} (.+)$","<b>$1</b>")
                    .replaceAll("\\*\\*([^*\\n]+)\\*\\*","<b>$1</b>").replaceAll("\u0060([^\u0060\\n]+)\u0060","<tt>$1</tt>").replace("\n","<br>");
                label(box,Html.fromHtml(html,Html.FROM_HTML_MODE_COMPACT));return;
            }
            SpannableString span=new SpannableString(part);
            Matcher m=Pattern.compile("--[^\\n]*|\\b(local|if|then|else|function|return|end|for|while|do|true|false|nil|in|repeat|until)\\b|\\b[0-9]+\\b").matcher(part);
            while(m.find())span.setSpan(new ForegroundColorSpan(m.group().startsWith("--")?0xffa4c699:0xff8fcaff),m.start(),m.end(),33);
            TextView t=label(box,span);t.setTypeface(Typeface.MONOSPACE);t.setBackgroundColor(0xff161c22);t.setTextColor(Color.WHITE);
            Button copy=new Button(this);copy.setText("Копировать код");box.addView(copy);
            copy.setOnClickListener(v->{getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Lua",part));copy.setText("Скопировано");});
        });
    }
    public Object onRetainNonConfigurationInstance(){return s;}
    protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);b.putString("project",s.project);b.putString("draft",input.getText().toString());
    }
    protected void onDestroy(){
        live.removeCallbacks(redraw);s.screen=null;
        if(!isChangingConfigurations())s.close();
        super.onDestroy();
    }
}
