package dev.ascii.engine;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.nio.file.Path;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class Main extends Activity {
    private EngineFiles fs; private Projects projects; private Library library; private Packages packages;
    private Saves saves; private Patches patches; private ProjectCompiler compiler; private Mods mods;
    private LinearLayout root,body; private ScrollView scroll; private CodeEditor editor;
    private Path project,exportFile; private String file,screen="library",exportName;
    private final Map<String,String> buffers=new LinkedHashMap<>();
    private final List<String> tabs=new ArrayList<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Runnable pending,draftTask; private GameView game; private String gameId,returnScreen; private boolean playingProject; private Path gamePath,mounted; private long played;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private PrivateKey signingKey; private String signingId;
    private int gameUiFlags;
    private TextView editorStatus;
    private static final int OPEN_PACKAGE=10,IMPORT_RESOURCE=11,EXPORT=12,TRUST_KEY=13,SIGN_KEY=14;
    interface Action {void run() throws Exception;}
    interface Choice {void choose(int index)throws Exception;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        android.widget.TextView status=new android.widget.TextView(this);
        status.setText("Проверка контрольных точек…");
        setContentView(status);
        worker.execute(()->{
            try{
                dev.ascii.engine.ai.tools.ProjectHistory.recoverAll(getFilesDir().toPath());
                runOnUiThread(()->{
                    if(!isFinishing()&&!isDestroyed())startAfterRecovery(b);
                });
            }catch(Exception e){
                android.util.Log.e("ASCIIEngine","Project recovery",e);
                runOnUiThread(()->{
                    if(!isFinishing()&&!isDestroyed())
                        status.setText("Не удалось восстановить проект. Работа с файлами остановлена. Перезапустите приложение.");
                });
            }
        });
    }
    private boolean startupReady,deferredIntent;
    private void startAfterRecovery(Bundle b){
        try{
            fs=new EngineFiles(this);projects=new Projects(fs);library=new Library(fs);packages=new Packages(fs);
            saves=new Saves(fs);mods=new Mods(this,fs);patches=new Patches(fs,packages,library);compiler=new ProjectCompiler(fs,projects);
            library.recover();
            if(b!=null && b.getString("export")!=null){exportFile=Paths.get(b.getString("export"));exportName=b.getString("exportName");}
            show("home");
            startupReady=true;if(b==null||deferredIntent)incoming(getIntent());
        }catch(Exception e){fail(e);}
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);if(!startupReady){deferredIntent=true;return;}safe(()->incoming(i));}
    private void incoming(Intent i)throws Exception{
        if(i!=null&&Intent.ACTION_VIEW.equals(i.getAction())&&i.getData()!=null)inspect(packages.importFile(this,i.getData()));
    }
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);if(exportFile!=null){b.putString("export",exportFile.toString());b.putString("exportName",exportName);}
        try{flush();}catch(Exception ignored){}
    }
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private void safe(Action a){try{a.run();}catch(Exception e){fail(e);}}
    private void fail(Exception e){
        if(isFinishing())return;
        android.util.Log.e("ASCIIEngine","Operation failed",e);
        String detail=e.getMessage()==null?e.toString():e.getMessage();
        if(e instanceof java.nio.file.AccessDeniedException)detail="Нет доступа к файлу: "+detail;
        new AlertDialog.Builder(this).setTitle("Не удалось выполнить действие").setMessage(detail).setPositiveButton("ОК",null).show();
    }
    private void message(String title,String s){new AlertDialog.Builder(this).setTitle(title).setMessage(s).setPositiveButton("ОК",null).show();}
    private void prompt(String title,String initial,java.util.function.Consumer<String> action){
        EditText e=new EditText(this);e.setSingleLine(true);e.setText(initial);e.setSelection(e.length());
        new AlertDialog.Builder(this).setTitle(title).setView(e).setPositiveButton("ОК",(d,w)->action.accept(e.getText().toString().trim())).setNegativeButton("Отмена",null).show();
    }
    private void choose(String title,List<String> items,Choice c){
        if(items.isEmpty()){message(title,"Список пуст");return;}
        new AlertDialog.Builder(this).setTitle(title).setItems(items.toArray(new String[0]),(d,n)->safe(()->c.choose(n))).setNegativeButton("Отмена",null).show();
    }
    private void confirm(String title,String msg,Action a){
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("Да",(d,n)->safe(a)).setNegativeButton("Отмена",null).show();
    }
    private void base(String title,boolean nav){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff14161a);
        root.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());return in;
        });
        setContentView(root);
        TextView header=label(title,20);
        header.setPadding(dp(16),dp(8),dp(12),dp(6));root.addView(header);
        if(nav){
            LinearLayout row=new LinearLayout(this);root.addView(row);
            String[] labels={"Главная","Проекты","Игры","Инструменты"};
            String[] ids={"home","projects","library","tools"};
            for(int i=0;i<ids.length;i++){
                String id=ids[i];
                Button tab=makeButton(labels[i],()->show(id));
                tab.setTextSize(12);
                if(id.equals(screen))tab.setBackgroundColor(0xff36566a);
                row.addView(tab,new LinearLayout.LayoutParams(0,-2,1));
            }
        }
    }

    private TextView label(String t,int size){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(0xffe1e4e9);return v;}
    private Button makeButton(String t,Action a){
        Button b=new Button(this);b.setText(t);b.setAllCaps(false);b.setTextColor(0xffe1e4e9);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xff303640);bg.setCornerRadius(dp(10));
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable pressed=new android.graphics.drawable.GradientDrawable();
        pressed.setColor(0xff466879);pressed.setCornerRadius(dp(10));
        states.addState(new int[]{android.R.attr.state_pressed},pressed);states.addState(new int[]{},bg);
        b.setBackgroundTintList(null);b.setBackground(states);b.setMinHeight(dp(44));b.setMinimumHeight(dp(44));
        b.setPadding(dp(8),dp(4),dp(8),dp(4));
        b.setOnClickListener(v->safe(a));return b;
    }
    private void content(){
        scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(12),dp(8),dp(12),dp(20));scroll.addView(body);
    }
    private void button(String t,Action a){body.addView(makeButton(t,a));}
    private void line(String t){TextView v=label(t,15);v.setPadding(dp(8),dp(8),dp(8),dp(8));body.addView(v);}
    private void show(String dest){
        safe(()->{
            flush();editor=null;
            screen=dest;base(dest.equals("editor")?"Редактор Lua":"ASCII ENGINE",!dest.equals("editor"));content();
            switch(dest){
                case "home":homePage();break;
                case "tools":
                    button("Ресурсы",()->show("resources"));
                    button("Обновления",()->show("updates"));
                    button("Сохранения",()->show("saves"));
                    button("Диагностика",()->show("diagnostics"));
                    button("Настройки",()->show("settings"));
                    button("Справка",()->show("help"));break;
                case "library":libraryPage();break;
                case "projects":projectPage();break;
                case "editor":if(project==null){line("Выберите проект");button("Проекты",()->show("projects"));}else editorPage();break;
                case "resources":resourcesPage();break;
                case "updates":line("Выберите .apatch для установленной игры.");button("Установить обновление",()->openDocument(OPEN_PACKAGE,"*/*"));button("Создать обновление",this::buildPatch);break;
                case "saves":savesPage();break;
                case "diagnostics":diagnostics();break;
                case "settings":settings();break;
                case "help":help();break;
            }
        });
    }
    private void homePage()throws Exception{
        button("Настройки генерации ИИ",()->dev.ascii.engine.ai.inference.GenerationDialog.show(this));
        button("ИИ-ассистент",()->safe(()->{
            ArrayList<String> ids=new ArrayList<>();
            for(Path path:projects.list())ids.add(path.getFileName().toString());
            flush();
            editor=null;buffers.clear();tabs.clear();
            startActivity(new Intent(this,dev.ascii.engine.ai.inference.ChatActivity.class)
                .putStringArrayListExtra("projects",ids)
                .putExtra("project",project==null?"":project.getFileName().toString()));
        }));
        line("ASCII Engine · мастерская");
        line("Создайте проект, напишите Lua и запустите его прямо в редакторе.");
        button("＋ Создать игру → редактор",this::newProject);
        if(project!=null&&Files.isDirectory(project))resumeButton(project);
        else {
            for(String id:projects.recent()) {
                Path recent=EngineFiles.resolve(fs.dir("projects"),id);
                if(Files.isRegularFile(recent.resolve("manifest.json"))) {
                    resumeButton(recent);
                    break;
                }
            }
        }
        line("Мои проекты · редактирование, сборка и удаление");
        button("Все проекты",()->show("projects"));
        line("Библиотека · запуск и управление установленными играми");
        button("Открыть библиотеку",()->show("library"));
        button("Установить игру (.agame)",()->openDocument(OPEN_PACKAGE,"*/*"));
        button("Установить обновление (.apatch)",()->openDocument(OPEN_PACKAGE,"*/*"));
    }
    private void libraryPage()throws Exception{
        button("Установить пакет",()->openDocument(OPEN_PACKAGE,"*/*"));
        SharedPreferences p=getPreferences(0);String query=p.getString("query","");boolean grid=p.getBoolean("grid",false);
        button("Поиск"+(query.isEmpty()?"":" · "+query),()->prompt("Поиск",query,s->{p.edit().putString("query",s).apply();show("library");}));
        button(grid?"Показать списком":"Показать сеткой",()->{p.edit().putBoolean("grid",!grid).apply();show("library");});
        String[] sorts={"Название","Последний запуск","Избранное","Дата установки"};
        button("Сортировка",()->choose("Сортировка",Arrays.asList(sorts),n->{p.edit().putInt("sort",n).apply();show("library");}));
        List<ProjectManifest> games=library.list();int sort=p.getInt("sort",0);
        games.sort((a,b)->{
            try{
                JSONObject x=library.stats(a.id),y=library.stats(b.id);
                if(sort==1)return Long.compare(y.optLong("lastPlayed"),x.optLong("lastPlayed"));
                if(sort==2){int c=Boolean.compare(y.optBoolean("favorite"),x.optBoolean("favorite"));if(c!=0)return c;}
                if(sort==3)return Long.compare(y.optLong("installed"),x.optLong("installed"));
            }catch(IOException ignored){}
            return a.title.compareToIgnoreCase(b.title);
        });
        LinearLayout row=null;int count=0;
        for(ProjectManifest m:games){
            if(!m.title.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))continue;
            JSONObject stats=library.stats(m.id);
            String title=(stats.optBoolean("favorite")?"★ ":"")+m.title+" · "+m.version;
            View card=gameCard(m,title,grid);
            if(grid){
                if(count++%2==0){row=new LinearLayout(this);body.addView(row);}
                row.addView(card,new LinearLayout.LayoutParams(0,-2,1));
            }else body.addView(card);
        }
        if(games.isEmpty()){
            line("Библиотека пуста. Создайте проект или установите .agame.");
            button("Создать проект",this::newProject);
        }
    }
    private View gameCard(ProjectManifest m,String title,boolean grid)throws IOException{
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setGravity(Gravity.START);
        card.setPadding(dp(8),dp(8),dp(8),dp(8));card.setBackgroundColor(0xff24272d);
        Path dir=library.path(m.id),image=EngineFiles.resolve(dir,grid?"cover.png":"icon.png");
        ImageView icon=new ImageView(this);icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if(Files.isRegularFile(image)){
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(image.toString(),o);
            o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>512)o.inSampleSize*=2;
            o.inJustDecodeBounds=false;icon.setImageBitmap(BitmapFactory.decodeFile(image.toString(),o));
        }else icon.setBackgroundColor(0xff383c44);
        card.addView(icon,new LinearLayout.LayoutParams(grid?-1:dp(52),grid?dp(90):dp(52)));
        TextView t=label(title,16);t.setPadding(dp(8),dp(8),dp(8),dp(8));card.addView(t);
        LinearLayout actions=new LinearLayout(this);
        actions.setOrientation(grid?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);card.addView(actions);
        actions.addView(makeButton("Запуск",()->launch(library.path(m.id),null)),new LinearLayout.LayoutParams(grid?-1:0,-2,grid?0:1));
        actions.addView(makeButton("Подробнее",()->gameDetails(m)),new LinearLayout.LayoutParams(grid?-1:0,-2,grid?0:1));
        LinearLayout management=new LinearLayout(this);
        management.setOrientation(grid?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);card.addView(management);
        management.addView(makeButton("Обновить",()->openDocument(OPEN_PACKAGE,"*/*")),new LinearLayout.LayoutParams(grid?-1:0,-2,grid?0:1));
        management.addView(makeButton("Удалить",()->removeGame(m.id)),new LinearLayout.LayoutParams(grid?-1:0,-2,grid?0:1));
        return card;
    }
    private void gameDetails(ProjectManifest m)throws Exception{
        JSONObject s=library.stats(m.id);
        String[] actions={"Запустить","Продолжить","Избранное","Сохранения","Создать рабочую копию","Удалить","Управление","Восстановить версию","Информация","Модификации","Настройки игры"};
        new AlertDialog.Builder(this).setTitle(m.title+" · "+m.version)
            .setItems(actions,(d,n)->safe(()->{
                switch(n){
                    case 0:launch(library.path(m.id),null);break;
                    case 1:
                    if(!saves.list(m.id).contains("auto")){message("Продолжить","Автосохранение отсутствует.");break;}
                    launch(library.path(m.id),"auto");break;
                    case 2:library.favorite(m.id,!s.optBoolean("favorite"));show("library");break;
                    case 3:saveSlots(m.id);break;
                    case 4:Path copy=projects.duplicate(library.path(m.id),m.title+" копия");openProject(copy);break;
                    case 5:removeGame(m.id);break;
                    case 6:controls(m.id);break;
                    case 7:restoreGame(m.id);break;
                    case 9:modsPage(m.id);break;
                    case 10:gameSettings(m.id);break;
                    case 8:message(m.title,m.description+"\n"+m.author+" · "+m.version+
                        "\nРазмер: "+EngineFiles.size(library.path(m.id))/1024+" КиБ\nВремя: "+s.optLong("playMs")/60000+" мин");break;
                }
            })).setNegativeButton("Закрыть",null).show();
    }
    private void removeGame(String id){
        new AlertDialog.Builder(this).setTitle("Удалить игру?").setItems(new String[]{"Оставить сохранения","Удалить вместе с сохранениями"},
            (d,n)->safe(()->{library.remove(id,n==0);show("library");})).setNegativeButton("Отмена",null).show();
    }
    private void launch(Path p,String slot)throws Exception{
        flush();ProjectManifest m=ProjectManifest.read(p);
        playingProject=p.toAbsolutePath().startsWith(fs.dir("projects"));
        String dataId=m.id;
        Path runtime=p;
        if(!playingProject)runtime=mods.mount(p,m.id);
        mounted=runtime.equals(p)?null:runtime.getParent();
        try{game=new GameView(this,runtime,playingProject?new Saves(fs,true):saves,dataId,slot,e->{stopGame();fail(e);});}
        catch(Exception e){if(mounted!=null){EngineFiles.delete(mounted);mounted=null;}throw e;}
        gameId=dataId;gamePath=p;returnScreen=screen;played=SystemClock.elapsedRealtime();
        FrameLayout f=new FrameLayout(this);f.setBackgroundColor(0xff000000);f.addView(game);
        Button exit=makeButton("Меню",this::gameMenu);
        exit.setContentDescription("Меню игры");
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);
        lp.setMargins(0,dp(8),dp(8),0);f.addView(exit,lp);
        gameUiFlags=getWindow().getDecorView().getSystemUiVisibility();
        immersiveGame();setContentView(f);game.requestFocus();
    }
    private void immersiveGame(){
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            |View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            |View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);if(focused&&game!=null)immersiveGame();
    }
    private void gameMenu(){
        if(game==null)return;game.pause(true);
        new AlertDialog.Builder(this).setTitle(game.profile()+"\n"+game.gpuProfile()).setItems(new String[]{"Продолжить","Экспорт кадра","Перезапуск","Выйти","Перезагрузить Lua","Диагностика изображения","Включить замеры GPU","Выключить замеры GPU","Начать трассировку Lua","Остановить трассировку Lua"},(d,n)->safe(()->{
            if(n==0)game.pause(false);
            if(n==1){
                GameView current=game;
                current.exportFrame(text -> safe(() -> {
                    if(game!=current)return;
                    Path out=EngineFiles.resolve(fs.dir("exports"),"frame.txt");
                    EngineFiles.text(out,text);current.pause(false);export(out,"frame.txt");
                }));
            }
            if(n==2){Path p=gamePath;stopGame();launch(p,null);}
            if(n==3)stopGame();
            if(n==4){try{flush();game.reload();}finally{game.pause(false);}}
            if(n==8){game.luaTrace(true);game.pause(false);Toast.makeText(this,"Трассировка включена",Toast.LENGTH_SHORT).show();}
            if(n==9){String trace=game.luaTraceText();game.luaTrace(false);
                new AlertDialog.Builder(this).setTitle("Трассировка Lua").setMessage(trace.isEmpty()?"Нет записей":trace)
                    .setPositiveButton("Продолжить",(dialog,which)->game.pause(false))
                    .setOnCancelListener(dialog->{if(game!=null)game.pause(false);}).show();}
            if(n==6||n==7){game.gpuTiming(n==6);game.pause(false);
                Toast.makeText(this,n==6?"Замеры включены. Откройте меню для результата.":"Замеры выключены",Toast.LENGTH_SHORT).show();}
            if(n==5){
                new AlertDialog.Builder(this).setTitle("Изображение")
                    .setItems(new String[]{"ASCII","Сцена без ASCII","Яркость ячеек","Индексы глифов","Дальность / туман","Сетка ячеек","Атлас символов","Цвета без глифов"},(dialog,mode)->{
                        if(game!=null){game.renderMode(mode);game.pause(false);}
                    }).setOnCancelListener(dialog->{if(game!=null)game.pause(false);}).show();
            }
        })).setOnCancelListener(d->game.pause(false)).show();
    }
    private void stopGame(){
        if(game==null)return;game.close();game=null;
        if(gameId!=null&&!playingProject)safe(()->library.launched(gameId,SystemClock.elapsedRealtime()-played));
        if(mounted!=null){try{EngineFiles.delete(mounted);}catch(IOException ignored){}mounted=null;}
        gameId=null;getWindow().getDecorView().setSystemUiVisibility(gameUiFlags);
        show(returnScreen==null?"library":returnScreen);
    }
    @Override protected void onPause(){if(game!=null){game.checkpoint();game.pause(true);}try{flush();}catch(Exception ignored){}super.onPause();}
    @Override protected void onResume(){super.onResume();if(game!=null)game.pause(false);}
    @Override protected void onDestroy(){if(game!=null)game.close();worker.shutdown();handler.removeCallbacksAndMessages(null);super.onDestroy();}
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(game!=null && e.getKeyCode()!=KeyEvent.KEYCODE_BACK){game.key(e.getKeyCode(),e.getAction()!=KeyEvent.ACTION_UP);return true;}
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed(){if(!startupReady){finish();return;}if(game!=null){gameMenu();return;}if(!screen.equals("home"))show("home");else super.onBackPressed();}
    private void newProject(){
        prompt("Название проекта","",name->safe(()->{
            new AlertDialog.Builder(this).setTitle("Начальный код").setItems(new String[]{"Начать с примера · можно сразу запустить","Пустой файл · написать с нуля"},(d,n)->safe(()->openProject(projects.create(name,n==0)))).show();
        }));
    }
    private void resumeButton(Path p){
        try{button("Продолжить · "+ProjectManifest.read(p).title,()->openProject(p));}
        catch(IOException ex){repairButton(p,ex);}
    }
    private void repairButton(Path p,IOException ex){
        String id=p.getFileName().toString();
        line(id+" · "+ex.getMessage());
        if(!(ex.getCause() instanceof org.json.JSONException))return;
        button("Восстановить manifest.json · "+id,()->confirm("Восстановить описание проекта?",
            "Сохраним повреждённый файл в backups. Создадим новое описание с именем папки и входом main.lua. Версия и автор будут сброшены. Код не изменится.",()->{
                ProjectManifest.validId(id);
                Path f=p.resolve("manifest.json");
                if(Files.isSymbolicLink(p)||Files.isSymbolicLink(f)||Files.isSymbolicLink(p.resolve("main.lua"))||!Files.isRegularFile(p.resolve("main.lua")))throw new IOException("Нужен существующий main.lua");
                try{ProjectManifest.read(p);return;}catch(IOException err){if(!(err.getCause() instanceof org.json.JSONException))throw err;}
                EngineFiles.copy(f,EngineFiles.resolve(fs.dir("backups"),"manifest-"+java.util.UUID.randomUUID()+".json"));
                ProjectManifest fixed=new ProjectManifest();fixed.id=id;fixed.title=id;fixed.save(p);
                if(p.equals(project))buffers.remove("manifest.json");
                show("projects");
            }));
    }
    private void openProject(Path p)throws Exception{
        flush();editor=null;project=p;file=ProjectManifest.read(p).entry;buffers.clear();tabs.clear();tabs.add(file);show("editor");
        Path draft=draftPath(file);
        if(Files.exists(draft)){
            String recovered=EngineFiles.read(draft);
            if(!recovered.equals(EngineFiles.read(EngineFiles.resolve(project,file))))
                confirm("Восстановить изменения?",file,()->{editor.replaceAll(recovered);flush();});
        }
    }
    private void projectPage()throws Exception{
        button("Создать проект",this::newProject);
        line("Для своей игры откройте «Код». Для проверки нажмите «Запуск». Кнопка «Собрать .agame» создаёт пакет игры, а не APK.");
        button("Импорт проекта (.aproject)",()->openDocument(OPEN_PACKAGE,"*/*"));
        try(java.nio.file.DirectoryStream<Path> dirs=Files.newDirectoryStream(fs.dir("projects"))){
            for(Path dir:dirs)if(!Files.isSymbolicLink(dir)&&Files.isRegularFile(dir.resolve("manifest.json"),java.nio.file.LinkOption.NOFOLLOW_LINKS)){
                try{ProjectManifest.read(dir);}catch(IOException err){repairButton(dir,err);}
            }
        }
        List<Path> list=projects.list();list.sort((a,b)->{
            try{return ProjectManifest.read(a).title.compareToIgnoreCase(ProjectManifest.read(b).title);}catch(IOException e){return 0;}
        });
        for(Path p:list){
            ProjectManifest m=ProjectManifest.read(p);
            LinearLayout card=new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(8),dp(8),dp(8),dp(8));
            card.setBackgroundColor(0xff24272d);
            card.addView(label(m.title+" · "+m.version,18));
            LinearLayout actions=new LinearLayout(this);
            card.addView(actions);
            actions.addView(makeButton("Код",()->openProject(p)),new LinearLayout.LayoutParams(0,-2,2));
            actions.addView(makeButton("Запуск",()->launch(p,null)),new LinearLayout.LayoutParams(0,-2,1));
            actions.addView(makeButton("Действия",()->projectActions(p,m)),new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout manage=new LinearLayout(this);card.addView(manage);
            manage.addView(makeButton("Собрать .agame",()->buildGame(p)),new LinearLayout.LayoutParams(0,-2,1));
            manage.addView(makeButton("Удалить",()->confirm("Удалить проект?",m.title,()->{
                projects.remove(p);if(p.equals(project)){project=null;buffers.clear();}show("projects");
            })),new LinearLayout.LayoutParams(0,-2,1));
            body.addView(card);
        }
    }
    private void projectActions(Path p,ProjectManifest m){
        new AlertDialog.Builder(this).setTitle(m.title).setItems(new String[]{"Редактировать","Метаданные","Дублировать","Снимок версии","Экспорт проекта","Собрать игру","Удалить"},
            (d,n)->safe(()->{
                switch(n){
                    case 0:openProject(p);break;
                    case 1:metadata(p,m);break;
                    case 2:prompt("Название копии",m.title+" копия",s->safe(()->openProject(projects.duplicate(p,s))));break;
                    case 3:projects.checkpoint(p);Toast.makeText(this,"Снимок сохранён",Toast.LENGTH_SHORT).show();break;
                    case 4:packExport(p,"aproject");break;
                    case 5:buildGame(p);break;
                    case 6:confirm("Удалить проект?",m.title,()->{projects.remove(p);if(p.equals(project)){project=null;buffers.clear();}show("projects");});break;
                }
            })).setNegativeButton("Закрыть",null).show();
    }
    private void metadata(Path p,ProjectManifest m){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText title=field(form,"Название",m.title),author=field(form,"Автор",m.author),
            version=field(form,"Версия",m.version),desc=field(form,"Описание",m.description);
        new AlertDialog.Builder(this).setTitle("Метаданные").setView(form).setPositiveButton("Сохранить",(d,n)->safe(()->{
            m.title=EngineFiles.name(title.getText().toString());m.author=author.getText().toString();m.version=version.getText().toString();m.description=desc.getText().toString();
            projects.saveMetadata(p,m);show("projects");
        })).setNegativeButton("Отмена",null).show();
    }
    private EditText field(LinearLayout parent,String hint,String value){
        EditText e=new EditText(this);e.setHint(hint);e.setText(value);parent.addView(e);return e;
    }
    private Path draftPath(String name)throws IOException{
        return EngineFiles.resolve(fs.dir("cache"),"drafts/"+ProjectManifest.read(project).id+"/"+name);
    }
    private void flush()throws IOException{
        if(draftTask!=null){handler.removeCallbacks(draftTask);draftTask=null;}
        if(pending!=null){handler.removeCallbacks(pending);pending=null;}
        if(editor!=null&&project!=null&&file!=null)buffers.put(file,editor.getText().toString());
        if(project==null)return;
        for(Map.Entry<String,String> b:buffers.entrySet()){
            Path p=EngineFiles.resolve(project,b.getKey());
            if(!Files.exists(p)||!EngineFiles.read(p).equals(b.getValue()))projects.saveFile(project,b.getKey(),b.getValue());
            Files.deleteIfExists(draftPath(b.getKey()));
        }
        if(editor!=null&&editorStatus!=null)editorStatus.setText(editor.cursorPosition()+" · сохранено");
    }
    private void editorPage()throws Exception{
        ProjectManifest manifest=ProjectManifest.read(project);
        TextView heading=label(manifest.title+"  /  "+file,16);
        heading.setSingleLine(true);heading.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        heading.setPadding(dp(12),dp(4),dp(12),dp(4));root.addView(heading);
        LinearLayout actions=new LinearLayout(this);root.addView(actions);
        actions.addView(makeButton("←",()->show("projects")),new LinearLayout.LayoutParams(0,-2,.45f));
        actions.addView(makeButton("Файлы",this::fileTree),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(makeButton("Запуск",()->{
            flush();ProjectCompiler.Result result=compiler.check(project);
            if(result.ok())launch(project,null);else showCompileErrors(result);
        }),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(makeButton("⋮ Действия",this::editorTools),new LinearLayout.LayoutParams(0,-2,1));
        HorizontalScrollView tabBar=new HorizontalScrollView(this);LinearLayout tabRow=new LinearLayout(this);
        tabBar.addView(tabRow);root.addView(tabBar);
        if(!tabs.contains(file))tabs.add(file);
        for(String tab:new ArrayList<>(tabs)){
            Button tabButton=makeButton((tab.equals(file)?"● ":"")+tab,()->selectFile(tab));
            tabButton.setOnLongClickListener(v->{safe(()->{
                flush();tabs.remove(tab);
                if(tab.equals(file)){editor=null;file=tabs.isEmpty()?ProjectManifest.read(project).entry:tabs.get(tabs.size()-1);}
                show("editor");
            });return true;});
            tabRow.addView(tabButton);
        }
        scroll.setVisibility(View.GONE);
        editor=new CodeEditor(this);editor.setTextSize(getPreferences(0).getInt("font",15));root.addView(editor,new LinearLayout.LayoutParams(-1,0,1));
        String text=buffers.get(file);if(text==null)text=EngineFiles.read(EngineFiles.resolve(project,file));
        editor.replaceAll(text);
        editorStatus=label("Автосохранение включено",13);
        editorStatus.setPadding(dp(12),dp(3),dp(8),dp(3));root.addView(editorStatus);
        editor.cursorChanged=()->{if(editor!=null&&editorStatus!=null)
            editorStatus.setText(editor.cursorPosition()+" · автосохранение");};
        editor.changed=()->{
            if(editorStatus!=null)editorStatus.setText("Изменения ожидают сохранения");
            if(pending!=null)handler.removeCallbacks(pending);
            if(draftTask!=null)handler.removeCallbacks(draftTask);
            draftTask=()->safe(()->{if(editor!=null&&project!=null)EngineFiles.text(draftPath(file),editor.getText().toString());});
            handler.postDelayed(draftTask,120);
            pending=()->safe(this::flush);handler.postDelayed(pending,900);
        };
        HorizontalScrollView keys=new HorizontalScrollView(this);LinearLayout keyRow=new LinearLayout(this);
        keys.addView(keyRow);root.addView(keys);
        for(String symbol:Arrays.asList("Tab","(",")","[","]","{","}","'",":",".","=","+","-","/")){
            Button key=makeButton(symbol,()->editor.insert(symbol.equals("Tab")?"  ":symbol));
            key.setMinHeight(dp(36));key.setMinimumHeight(dp(36));keyRow.addView(key);
        }
        editor.requestFocus();
    }
    private void editorTools(){
        List<String> options=Arrays.asList("Сохранить", "Проверить Lua", "Собрать .agame", "Консоль Lua",
            "Поиск", "Заменить", "Поиск в проекте", "Отменить", "Повторить", "К строке",
            "Справка API", "Вставить пример", "Сцена", "Сенсорное управление", "Клавиатура", "Все проекты");
        choose("Действия с проектом",options,n->{
            switch(n){
                case 0:flush();break;
                case 1:checkProject();break;
                case 2:buildGame(project);break;
                case 3:console();break;
                case 4:search();break;
                case 5:replace();break;
                case 6:projectSearch();break;
                case 7:editor.undo();break;
                case 8:editor.redo();break;
                case 9:prompt("Номер строки","1",v->safe(()->editor.line(Integer.parseInt(v))));break;
                case 10:completion();break;
                case 11:confirm("Заменить содержимое файла?",file,()->{
                    editor.setSelection(0,editor.length());editor.insert(Projects.starter());
                });break;
                case 12:sceneEditor();break;
                case 13:controls("dev-"+ProjectManifest.read(project).id);break;
                case 14:editor.requestFocus();android.view.inputmethod.InputMethodManager ime=
                    (android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
                    if(ime!=null)ime.showSoftInput(editor,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);break;
                case 15:show("projects");break;
            }
        });
    }
    private void fileTree()throws Exception{
        flush();List<String> files=projects.files(project);List<String> options=new ArrayList<>(Arrays.asList("+ Файл","+ Каталог","Импорт ресурса","Снимок версии","История файла","Удалить текущий файл"));
        options.addAll(files);
        choose("Файлы проекта",options,n->{
            if(n==0){prompt("Относительный путь","scripts/module.lua",s->safe(()->{
                Path p=EngineFiles.resolve(project,s);if(Files.exists(p))throw new IOException("Файл существует");
                EngineFiles.text(p,"");selectFile(s);
            }));}
            else if(n==1)prompt("Каталог","scripts",s->safe(()->{Files.createDirectories(EngineFiles.resolve(project,s));fileTree();}));
            else if(n==2)openDocument(IMPORT_RESOURCE,"*/*");
            else if(n==3){projects.checkpoint(project);Toast.makeText(this,"Снимок сохранён",Toast.LENGTH_SHORT).show();}
            else if(n==4)fileHistory();
            else if(n==5){
                String target=file;
                if(target.equals(ProjectManifest.read(project).entry))throw new IOException("Нельзя удалить точку входа");
                confirm("Удалить файл?",target,()->{
                    flush();
                    Path source=EngineFiles.resolve(project,target);
                    Path backup=EngineFiles.resolve(fs.dir("backups"),"deleted-"+UUID.randomUUID());
                    EngineFiles.copy(source,backup);Files.delete(source);
                    buffers.remove(target);tabs.remove(target);
                    file=ProjectManifest.read(project).entry;editor=null;show("editor");
                });
            }
            else selectFile(files.get(n-6));
        });
    }
    private void fileHistory()throws Exception{
        List<Path> paths=new ArrayList<>();List<String> names=new ArrayList<>();
        String id=ProjectManifest.read(project).id;
        Path base=EngineFiles.resolve(fs.dir("backups"),"project-"+id);
        if(Files.isDirectory(base))try(DirectoryStream<Path> ds=Files.newDirectoryStream(base)){
            for(Path p:ds)try{
                String rel=EngineFiles.read(p.resolve("path.txt"));
                if(rel.equals(file)){paths.add(p.resolve("content"));names.add(p.getFileName().toString());}
            }catch(IOException ignored){}
        }
        choose("История · "+file,names,n->confirm("Восстановить файл?",file,()->{
            editor.replaceAll(EngineFiles.read(paths.get(n)));flush();
        }));
    }
    private void selectFile(String name)throws Exception{
        flush();Path p=EngineFiles.resolve(project,name);
        if(!Files.isRegularFile(p))throw new IOException("Файл отсутствует");
        if(!name.matches("(?i).*\\.(lua|json|txt|vert|frag|glsl|md|csv|xml)$")){preview(p);return;}
        editor=null;file=name;if(!tabs.contains(name))tabs.add(name);show("editor");
    }
    private void preview(Path p)throws Exception{
        String n=p.getFileName().toString().toLowerCase(Locale.ROOT);
        if(n.matches(".*\\.(png|jpg|jpeg|webp)$")){
            BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;BitmapFactory.decodeFile(p.toString(),opt);
            opt.inSampleSize=Math.max(1,Math.max(opt.outWidth,opt.outHeight)/1024);opt.inJustDecodeBounds=false;
            ImageView image=new ImageView(this);image.setImageBitmap(BitmapFactory.decodeFile(p.toString(),opt));
            new AlertDialog.Builder(this).setTitle(n).setView(image).setPositiveButton("ОК",null).show();
        }else if(n.matches(".*\\.(mp3|ogg|wav|m4a)$")){
            android.media.MediaPlayer player=new android.media.MediaPlayer();
            try{player.setDataSource(p.toString());player.prepare();player.start();
                new AlertDialog.Builder(this).setTitle(n).setPositiveButton("Стоп",(d,i)->player.release())
                    .setOnCancelListener(d->player.release()).show();
            }catch(Exception e){player.release();throw e;}
        }else message(n,Files.size(p)+" байт");
    }
    private void search(){
        prompt("Поиск в редакторе","",q->editor.find(q,false,""));
        // Project search is available from the console command search.
    }
    private void replace(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText from=field(form,"Найти",""),to=field(form,"Заменить на","");
        new AlertDialog.Builder(this).setTitle("Заменить все").setView(form).setPositiveButton("Заменить",(d,n)->
            editor.find(from.getText().toString(),true,to.getText().toString())).setNegativeButton("Отмена",null).show();
    }
    private void projectSearch(){
        prompt("Поиск в проекте","",q->safe(()->{
            flush();if(q.isEmpty())return;List<String> names=new ArrayList<>(),labels=new ArrayList<>();List<Integer> lines=new ArrayList<>();
            for(String n:projects.files(project))if(n.endsWith(".lua")){
                String[] text=EngineFiles.read(EngineFiles.resolve(project,n)).split("\n",-1);
                for(int i=0;i<text.length&&names.size()<500;i++)if(text[i].contains(q)){names.add(n);lines.add(i+1);labels.add(n+":"+(i+1)+" "+text[i]);}
            }
            choose("Результаты",labels,n->{selectFile(names.get(n));editor.line(lines.get(n));});
        }));
    }
    private void completion(){
        List<String> api=Arrays.asList("engine.size","ascii.text","ascii.put","ascii.line","ascii.get","ascii.clear","ascii.fill","ascii.rect",
            "ascii.blit","ascii.setPalette","ascii.setGradient","ascii.exportTxt","camera.set","camera.fov","camera.screenPointToRay",
            "entity.sphere","entity.position","entity.remove","scene.clear","physics.body","physics.velocity","physics.raycast",
            "physics.raycastAll","physics.addForce","physics.addImpulse","physics.gravity","world.height","world.noise","input.touches",
            "input.sensor","input.vibrate","storage.save","storage.load","resources.read","audio.play","audio.stop","audio.volume",
            "animation.play","animation.pause","animation.resume","animation.seek","animation.speed","animation.stop","time.now",
            "vec3.new","vec3.dot","vec3.cross","vec3.normalize","mat4.inverse","mat4.transform","quat.slerp","noise.fbm",
            "noise.simplex2","noise.perlin3","graphics.paletteMode","debug.timings","debug.log");
        choose("API",api,n->editor.insert(api.get(n)));
    }
    private void checkOrThrow(Path p)throws Exception{
        ProjectCompiler.Result r=compiler.check(p);if(!r.ok())throw new IOException(android.text.TextUtils.join("\n",r.errors));
    }
    private void checkProject()throws Exception{
        flush();ProjectCompiler.Result r=compiler.check(project);
        if(r.ok()){message("Проверка","Ошибок нет. Скомпилировано "+r.compiled+", из кэша "+r.cached);return;}
        showCompileErrors(r);
    }
    private void showCompileErrors(ProjectCompiler.Result r){
        choose("Ошибки · выберите для перехода",r.errors,n->{
            String err=r.errors.get(n);for(String f:projects.files(project))if(err.startsWith(f+":")){
                selectFile(f);
                java.util.regex.Matcher line=java.util.regex.Pattern.compile("(?:^|:)([0-9]+)(?=[:\\s])").matcher(err.substring(f.length()));
                if(line.find()&&editor!=null){CodeEditor target=editor;int number=Integer.parseInt(line.group(1));target.post(()->target.line(number));}
                break;
            }
        });
    }
    private void console(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        TextView output=label("help — команды и Lua",14);form.addView(output);
        EditText cmd=field(form,"Команда или Lua","");cmd.setSingleLine(true);
        final ConsoleSession session;
        try{session=new ConsoleSession(project);}catch(IOException e){fail(e);return;}
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Консоль").setView(form).setPositiveButton("Выполнить",null)
            .setNegativeButton("Закрыть",null).create();
        d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{
            try{flush();String s=cmd.getText().toString().trim();if(s.equals("clear"))output.setText("");
                else {String result=command(s,session);output.append("\n> "+s+"\n"+result);}cmd.setText("");}
            catch(Exception e){output.append("\n"+e.getMessage());}
        }));d.show();
    }
    private final class ConsoleSession {
        Path cwd;final Path base;final LuaRuntime lua;
        ConsoleSession(Path base)throws IOException{this.base=base;cwd=base;lua=new LuaRuntime(base);}
        Path path(String s)throws IOException{
            Path candidate=cwd.resolve(s).normalize();
            if(!candidate.startsWith(base))throw new IOException("Выход за пределы проекта");
            if(candidate.equals(base))return base;
            return EngineFiles.resolve(base,base.relativize(candidate).toString());
        }
    }
    private String command(String input,ConsoleSession session)throws Exception{
        String[] parts=input.split("\\s+",2);String arg=parts.length>1?parts[1]:"";
        switch(parts[0]){
            case "help":return "clear ls cd mkdir new open edit save run stop compile build check debug package patch export search replace";
            case "clear":return "";
            case "ls":{
                List<String> names=new ArrayList<>();try(DirectoryStream<Path> ds=Files.newDirectoryStream(session.cwd)){
                    for(Path p:ds)names.add(p.getFileName().toString()+(Files.isDirectory(p)?"/":""));
                }return android.text.TextUtils.join("\n",names);
            }
            case "mkdir":Files.createDirectories(session.path(arg));return "Создано";
            case "new":{Path p=session.path(arg);if(Files.exists(p))throw new IOException("Файл существует");EngineFiles.text(p,"");return "Создано";}
            case "open":case "edit":selectFile(session.base.relativize(session.path(arg)).toString());return "Открыто";
            case "cd":{Path p=arg.isEmpty()?session.base:session.path(arg);if(!Files.isDirectory(p))throw new IOException("Каталог отсутствует");session.cwd=p;return session.base.relativize(p).toString();}
            case "save":flush();return "Сохранено";
            case "compile":case "check":case "debug":checkOrThrow(project);return "Ошибок нет";
            case "run":checkOrThrow(project);handler.post(()->safe(()->launch(project,null)));return "Запуск";
            case "stop":if(game!=null)stopGame();return "Остановлено";
            case "build":case "package":handler.post(()->safe(()->buildGame(project)));return "Сборка";
            case "patch":handler.post(this::buildPatch);return "Выбор версий";
            case "export":handler.post(()->safe(()->packExport(project,"aproject")));return "Экспорт";
            case "search":handler.post(this::projectSearch);return "";
            case "replace":handler.post(this::replace);return "";
            default:return session.lua.evaluate(input);
        }
    }
    private void resourcesPage()throws Exception{
        button("Выбрать проект",()->chooseProject(p->{flush();editor=null;buffers.clear();project=p;file=ProjectManifest.read(p).entry;tabs.clear();tabs.add(file);show("resources");}));
        if(project==null){line("Выберите проект для просмотра ресурсов");return;}
        button("Импорт ресурса",()->openDocument(IMPORT_RESOURCE,"*/*"));
        for(String n:projects.files(project))button(n,()->preview(EngineFiles.resolve(project,n)));
    }
    interface PathChoice {void accept(Path p)throws Exception;}
    private void chooseProject(PathChoice c)throws Exception{
        List<Path> paths=projects.list();List<String> names=new ArrayList<>();
        for(Path p:paths)names.add(ProjectManifest.read(p).title);
        choose("Проекты",names,n->c.accept(paths.get(n)));
    }
    private void buildGame(Path p)throws Exception{
        flush();ProjectManifest m=ProjectManifest.read(p);Path out=EngineFiles.resolve(fs.dir("exports"),UUID.randomUUID()+".agame");
        background("Сборка",()->compiler.build(p,out,packages),()->
            choose("Игра собрана",Arrays.asList("Установить в библиотеку","Экспортировать .agame"),n->{
                if(n==0)inspect(out);else export(out,m.title+".agame");
            }));
    }
    private void packExport(Path p,String type)throws Exception{
        flush();ProjectManifest m=ProjectManifest.read(p);Path out=EngineFiles.resolve(fs.dir("exports"),UUID.randomUUID()+"."+type);
        background("Упаковка",()->packages.pack(p,out,type,m.id,m.version,null),()->export(out,m.title+"."+type));
    }
    private void background(String title,Action task,Action done){
        ProgressDialog dlg=new ProgressDialog(this);dlg.setMessage(title);dlg.setCancelable(false);dlg.show();
        worker.execute(()->{
            try{task.run();runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){dlg.dismiss();safe(done);}});}
            catch(Exception e){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){dlg.dismiss();fail(e);}});}
        });
    }
    private void openDocument(int request,String type){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i,request);
    }
    private void export(Path p,String name){
        exportFile=p;exportName=name;
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name),EXPORT);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null){if(request==EXPORT){exportFile=null;exportName=null;}return;}
        Uri uri=data.getData();safe(()->{
            if(request==EXPORT&&exportFile!=null){EngineFiles.exportUri(this,uri,exportFile);exportFile=null;exportName=null;return;}
            if(request==OPEN_PACKAGE){inspect(packages.importFile(this,uri));return;}
            if(request==IMPORT_RESOURCE&&project!=null){
                String name=displayName(uri);String relative="resources/"+name;
                Path dest=EngineFiles.resolve(project,relative);
                if(Files.exists(dest))throw new IOException("Ресурс уже существует");
                EngineFiles.importUri(this,uri,dest,Packages.MAX_FILE);show("resources");return;
            }
            if(request==TRUST_KEY||request==SIGN_KEY){
                Path tmp=Files.createTempFile(fs.dir("temporary"),"key-",".der");
                try{
                    EngineFiles.importUri(this,uri,tmp,65536);byte[] bytes=Files.readAllBytes(tmp);
                    if(request==TRUST_KEY){
                        KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(bytes));
                        prompt("ID доверенного ключа","",s->safe(()->{
                            String id=ProjectManifest.validId(s);confirm("Доверять ключу?",id,()->{
                                EngineFiles.write(EngineFiles.resolve(fs.dir("settings"),"trusted-keys/"+id+".der"),bytes);
                            });
                        }));
                    }else{
                        signingKey=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(bytes));
                        prompt("ID ключа подписи",signingId==null?"":signingId,s->safe(()->{signingId=ProjectManifest.validId(s);}));
                    }
                }finally{Files.deleteIfExists(tmp);}
            }
        });
    }
    private String displayName(Uri uri)throws IOException{
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()){String n=c.getString(0);if(n!=null&&!n.contains("/")&&!n.contains("\\")&&!n.equals(".."))return n;}
        }throw new IOException("Имя файла недоступно");
    }
    private void inspect(Path archive)throws Exception{
        Path tmp=Files.createTempDirectory(fs.dir("temporary"),"inspect-");
        final Packages.Info[] result=new Packages.Info[1];
        background("Проверка пакета",()->{
            try{result[0]=packages.unpack(archive,tmp.resolve("content"),false);}
            catch(Exception e){EngineFiles.delete(tmp);throw e;}
        },()->{
            Packages.Info info=result[0];
            boolean replacing=info.type.equals("agame") &&
                Files.exists(EngineFiles.resolve(fs.dir("games"),info.id));
            boolean[] accepted={false};
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(info.type+" · "+info.id)
                .setMessage("Версия "+info.version+"\n"+info.bytes/1024+" КиБ\n"+
                    (info.authenticated?"Подпись проверена":"Без подтверждённой подписи")+
                    (replacing?"\nИгра будет заменена. Сохранения останутся.":""))
                .setPositiveButton(replacing?"Заменить":"Установить",(d,n)->{
                    accepted[0]=true;
                    background("Установка",()->{
                        try { installPackage(info,replacing); }
                        finally { EngineFiles.delete(tmp); }
                    },()->{
                        switch(info.type){
                            case "aproject": openProject(projects.open(info.id));break;
                            case "asave": show("saves");break;
                            case "apack": show("resources");break;
                            default: show("library");
                        }
                        if(info.type.equals("agame"))
                            confirm("Установлено","Запустить игру?",()->launch(library.path(info.id),null));
                    });
                }).setNegativeButton("Отмена",null).create();
            dialog.setOnDismissListener(d->{
                if(!accepted[0])try{EngineFiles.delete(tmp);}catch(IOException ignored){}
            });
            dialog.show();
        });
    }
    private void installPackage(Packages.Info info,boolean replacing)throws Exception {
        switch(info.type) {
            case "agame": library.install(info.contents,replacing,info.signerFingerprint);break;
            case "apatch": patches.apply(info);break;
            case "aproject":
                ProjectManifest m=ProjectManifest.read(info.contents);
                Path dest=EngineFiles.resolve(fs.dir("projects"),m.id);
                if(Files.exists(dest))throw new IOException("Проект с таким ID уже существует");
                EngineFiles.copy(info.contents,dest);
                break;
            case "asave": saves.importSave(info.contents,info.id);break;
            case "amod": mods.install(info.contents,info.id);break;
            case "apack":
                Path resources=EngineFiles.resolve(fs.dir("resources"),info.id);
                if(Files.exists(resources))throw new IOException("Такой пакет уже установлен");
                EngineFiles.copy(info.contents,resources);
                break;
            default: throw new IOException("Неизвестный тип пакета");
        }
    }
    private void buildPatch(){
        safe(()->{
            flush();
            if(signingKey==null||signingId==null){
                new AlertDialog.Builder(this).setTitle("Подпись обновления").setMessage("Выберите RSA PKCS#8 DER ключ и его ID.")
                    .setPositiveButton("Выбрать",(d,n)->openDocument(SIGN_KEY,"*/*")).setNegativeButton("Отмена",null).show();return;
            }
            List<Path> paths=new ArrayList<>(projects.list());
            for(ProjectManifest m:library.list())paths.add(library.path(m.id));
            try(DirectoryStream<Path> ds=Files.newDirectoryStream(fs.dir("backups"))){
                for(Path p:ds)try{ProjectManifest.read(p);paths.add(p);}catch(IOException ignored){}
            }
            List<String> names=new ArrayList<>();
            for(Path p:paths){ProjectManifest m=ProjectManifest.read(p);names.add(m.title+" · "+m.version+" · "+p.getFileName());}
            choose("Исходная версия",names,a->choose("Целевая версия",names,b->{
                Path out=EngineFiles.resolve(fs.dir("exports"),UUID.randomUUID()+".apatch");
                background("Сборка обновления",()->patches.build(paths.get(a),paths.get(b),out,signingKey,signingId),
                    ()->export(out,"update.apatch"));
            }));
        });
    }
    private void modsPage(String id)throws Exception{
        List<String> names=mods.list(id);boolean[] enabled=new boolean[names.size()];
        for(int i=0;i<names.size();i++)enabled[i]=mods.enabled(id,names.get(i));
        if(names.isEmpty()){message("Модификации","Установите пакет .amod");return;}
        new AlertDialog.Builder(this).setTitle("Модификации").setMultiChoiceItems(names.toArray(new String[0]),enabled,
            (d,n,checked)->mods.enable(id,names.get(n),checked)).setPositiveButton("Готово",null).show();
    }
    private void gameSettings(String id){
        SharedPreferences p=getSharedPreferences("game-"+id,0);LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText grid=field(form,"Ширина сетки 32–240",""+p.getInt("gridWidth",getPreferences(0).getInt("gridWidth",60)));
        CheckBox fps=new CheckBox(this);fps.setText("Экономичный режим · 30 FPS");fps.setChecked(p.getInt("fps",60)==30);form.addView(fps);
        new AlertDialog.Builder(this).setTitle("Настройки игры").setView(form).setPositiveButton("Сохранить",(d,n)->safe(()->{
            int w=Integer.parseInt(grid.getText().toString());if(w<32||w>240)throw new IOException("Диапазон 32–240");
            p.edit().putInt("gridWidth",w).putInt("fps",fps.isChecked()?30:60).apply();
        })).setNeutralButton("Сброс",(d,n)->p.edit().clear().apply()).setNegativeButton("Отмена",null).show();
    }
    private void sceneEditor()throws Exception{
        flush();Path scene=EngineFiles.resolve(project,"scenes/main.scene.json");
        SceneDocument doc=SceneDocument.read(scene);SceneEditor view=new SceneEditor(this,doc);
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.addView(view,new LinearLayout.LayoutParams(-1,dp(300)));
        form.addView(makeButton("Добавить объект",()->{SceneDocument.Node n=new SceneDocument.Node();doc.nodes.add(n);view.selected=n;view.invalidate();}));
        form.addView(makeButton("Свойства",()->{
            SceneDocument.Node n=view.selected;if(n==null){message("Сцена","Выберите объект");return;}
            LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);
            EditText name=field(fields,"Имя",n.name),x=field(fields,"X",""+n.x),y=field(fields,"Y",""+n.y),
                z=field(fields,"Z",""+n.z),r=field(fields,"Радиус",""+n.r),color=field(fields,"Цвет ARGB",""+Integer.toHexString(n.color));
            CheckBox dynamic=new CheckBox(this);dynamic.setText("Динамический");dynamic.setChecked(n.dynamic);fields.addView(dynamic);
            new AlertDialog.Builder(this).setTitle("Свойства").setView(fields).setPositiveButton("ОК",(d,k)->safe(()->{
                double xx=Double.parseDouble(x.getText().toString()),yy=Double.parseDouble(y.getText().toString()),
                    zz=Double.parseDouble(z.getText().toString()),rr=Double.parseDouble(r.getText().toString());
                int col=(int)Long.parseLong(color.getText().toString(),16);
                if(!Double.isFinite(xx)||!Double.isFinite(yy)||!Double.isFinite(zz)||!Double.isFinite(rr)||rr<=0)throw new IOException("Неверные координаты");
                n.name=name.getText().toString();n.x=xx;n.y=yy;n.z=zz;n.r=rr;n.color=col;n.dynamic=dynamic.isChecked();view.invalidate();
            })).setNegativeButton("Отмена",null).setNeutralButton("Удалить",(d,k)->{doc.nodes.remove(n);view.selected=null;view.invalidate();}).show();
        }));
        new AlertDialog.Builder(this).setTitle("Редактор сцены · вид сверху").setView(form).setPositiveButton("Сохранить",(d,n)->safe(()->doc.save(scene)))
            .setNegativeButton("Отмена",null).show();
    }
    private void restoreGame(String id)throws Exception{
        List<Path> paths=new ArrayList<>();List<String> names=new ArrayList<>();
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(fs.dir("backups"),"game-"+id+"-*")){
            for(Path p:ds)try{ProjectManifest m=ProjectManifest.read(p);if(m.id.equals(id)){paths.add(p);names.add(m.version+" · "+p.getFileName());}}catch(IOException ignored){}
        }
        choose("Предыдущая версия",names,n->confirm("Восстановить?",names.get(n),()->{library.install(paths.get(n),true,library.stats(id).optString("signerFingerprint",null));show("library");}));
    }
    private void controls(String id){
        TouchControls layout=new TouchControls(this,id);layout.editing=true;
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        form.addView(label("Перетаскивайте элементы. Параметры доступны в списке.",15));
        form.addView(layout,new LinearLayout.LayoutParams(-1,dp(300)));
        Button add=makeButton("Добавить",()->prompt("Имя элемента","move",name->
            choose("Тип",Arrays.asList("joystick","floating","swipe","button","wheel","pedal"),n->{
                layout.add(ProjectManifest.validId(name),Arrays.asList("joystick","floating","swipe","button","wheel","pedal").get(n));
            })));
        form.addView(add);
        form.addView(makeButton("Параметры элемента",()->{
            List<String> names=new ArrayList<>();for(TouchControls.Control c:layout.list())names.add(c.id+" · "+c.type);
            choose("Элемент",names,n->{
                TouchControls.Control c=layout.list().get(n);LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);
                EditText radius=field(fields,"Радиус 0.02–0.5",""+c.r),alpha=field(fields,"Прозрачность 0–1",""+c.alpha),
                    sensitivity=field(fields,"Чувствительность 0.1–4",""+c.sensitivity);
                new AlertDialog.Builder(this).setTitle(c.id).setView(fields).setPositiveButton("Сохранить",(d,k)->safe(()->{
                    c.r=Math.max(.02f,Math.min(.5f,Float.parseFloat(radius.getText().toString())));
                    c.alpha=Math.max(0,Math.min(1,Float.parseFloat(alpha.getText().toString())));
                    c.sensitivity=Math.max(.1f,Math.min(4,Float.parseFloat(sensitivity.getText().toString())));
                    layout.save();
                })).setNegativeButton("Отмена",null).setNeutralButton("Удалить",(d,k)->layout.remove(c)).show();
            });
        }));
        new AlertDialog.Builder(this).setTitle("Сенсорное управление").setView(form).setPositiveButton("Готово",(d,n)->layout.save()).show();
    }
    private void savesPage()throws Exception{
        button("Импорт сохранения",()->openDocument(OPEN_PACKAGE,"*/*"));
        Path base=fs.dir("saves");
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(base)){
            for(Path p:ds)if(Files.isDirectory(p)){
                String id=p.getFileName().toString();button(id,()->saveSlots(id));
            }
        }
    }
    private void saveSlots(String id)throws Exception{
        List<String> slots=saves.list(id);List<String> options=new ArrayList<>(slots);options.add("Резервные копии");
        choose("Сохранения · "+id,options,n->{
            if(n==slots.size()){
                List<Path> backups=saves.backups(id);List<String> names=new ArrayList<>();
                for(Path p:backups)names.add(p.getFileName().toString());
                choose("Резервные копии",names,k->confirm("Восстановить?",names.get(k),()->saves.restore(backups.get(k),id)));
                return;
            }
            String slot=slots.get(n);
            new AlertDialog.Builder(this).setTitle(slot).setItems(new String[]{"Проверить","Экспорт","Удалить"},(d,a)->safe(()->{
                if(a==0)message(slot,"Целостность подтверждена. "+saves.load(id,slot).length()+" символов");
                if(a==1){
                    Path out=EngineFiles.resolve(fs.dir("exports"),UUID.randomUUID()+".asave");saves.export(id,slot,out,packages);export(out,slot+".asave");
                }
                if(a==2)confirm("Удалить сохранение?",slot,()->{saves.remove(id,slot);show("saves");});
            })).setNegativeButton("Отмена",null).show();
        });
    }
    private void diagnostics(){
        Runtime r=Runtime.getRuntime();line("Память приложения · "+(r.totalMemory()-r.freeMemory())/1048576+" МиБ");
        button("Журнал",()->{
            Path dir=fs.dir("logs");List<Path> paths=new ArrayList<>();List<String> names=new ArrayList<>();
            try(DirectoryStream<Path> ds=Files.newDirectoryStream(dir)){for(Path p:ds){paths.add(p);names.add(p.getFileName().toString());}}
            choose("Журналы",names,n->message(names.get(n),EngineFiles.read(paths.get(n))));
        });
        button("Диагностическая GPU-сцена",()->startActivity(new Intent(this,Landscape.class)));
        button("Проверить проект",()->chooseProject(p->{ProjectCompiler.Result r1=compiler.check(p);
            message("Проверка",r1.ok()?"Ошибок нет":android.text.TextUtils.join("\n",r1.errors));}));
    }
    private void settings(){
        button("Модели ИИ",()->startActivity(new Intent(this,dev.ascii.engine.ai.inference.ModelsActivity.class)));
        button("Импорт модели GGUF",()->startActivity(new Intent(this,dev.ascii.engine.ai.inference.ImportActivity.class)));
        SharedPreferences p=getPreferences(0);
        button("Доверенные ключи · импорт DER",()->openDocument(TRUST_KEY,"*/*"));
        button("Ключ подписи · PKCS#8 DER",()->openDocument(SIGN_KEY,"*/*"));
        button("Убрать ключ подписи из памяти",()->{signingKey=null;signingId=null;Toast.makeText(this,"Удалён",Toast.LENGTH_SHORT).show();});
        button("Размер редактора · "+p.getInt("font",15),()->prompt("Размер шрифта",""+p.getInt("font",15),s->safe(()->{
            int n=Integer.parseInt(s);if(n<10||n>32)throw new IOException("Диапазон 10–32");
            p.edit().putInt("font",n).apply();show("settings");
        })));
        String[] palettes={"Монохром","16 цветов","256 цветов","Truecolor","Оттенки серого"};
        button("Палитра · "+palettes[Math.max(0,Math.min(4,p.getInt("palette",3)))],()->
            choose("Палитра",Arrays.asList(palettes),n->{p.edit().putInt("palette",n).apply();show("settings");}));
        button("Частота кадров · "+p.getInt("fps",60),()->{p.edit().putInt("fps",p.getInt("fps",60)==60?30:60).apply();show("settings");});
        button("Сетка · "+p.getInt("gridWidth",60),()->prompt("Ширина сетки",""+p.getInt("gridWidth",60),s->safe(()->{
            int n=Integer.parseInt(s);if(n<32||n>240)throw new IOException("Диапазон 32–240");
            p.edit().putInt("gridWidth",n).apply();show("settings");
        })));
    }
    private void help(){
        line("Создайте проект в разделе «Проекты». Точка входа задаётся в manifest.json.");
        line("Lua: init(), update(dt), fixedUpdate(dt), draw(), touchDown(id,x,y), touchMove(id,x,y), touchUp(id,x,y), keyDown(code), keyUp(code), shutdown(). Координаты касаний от 0 до 1.");
        line("ascii.text(x,y,text), ascii.put(x,y,char), ascii.line(x,y,x2,y2,char), ascii.get(x,y), engine.size().");
        line("camera.set(x,y,z,yaw,pitch), entity.sphere(x,y,z,r), entity.position(id[,x,y,z]), physics.velocity(id,x,y,z), physics.raycast(x,y,z,dx,dy,dz,max).");
        line("storage.save(slot,text), storage.load(slot), resources.read(path), audio.play(path,loop), audio.stop(path).");
        line("Пакеты: .agame — установка игры, .apatch — обновление, .aproject — проект, .asave — сохранение, .amod — модификация, .apack — ресурсы.");
        line("Исходный код: .lua. Редактор открывает также .json, .txt, .vert, .frag, .glsl, .md, .csv и .xml. Модели: .obj. Изображения: .png, .jpg, .jpeg, .webp. Звук: .mp3, .ogg, .wav, .m4a. Поддержка зависит от конкретного действия и кодеков устройства.");
        button("Редактор",()->show("editor"));
    }
}
