package dev.ascii.engine;
import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.content.*;
import java.io.*;
import java.nio.file.*;
import org.luaj.vm2.*;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.compiler.LuaC;

public class Main extends Activity {
 LinearLayout list;
 File project;
 EditText code;
 Stage stage;
 int cols=96,limit=30;
 String digest(String s)throws Exception{
  byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
  return String.format(java.util.Locale.ROOT,"%064x",new java.math.BigInteger(1,hash));
 }
 String applyPatch(String src,String patch)throws Exception{
  if(!patch.startsWith("ASCII-PATCH/1\n"))return patch;
  org.json.JSONObject p=new org.json.JSONObject(patch.substring(14));
  if(!project.getName().equals(p.getString("file"))||!digest(src).equals(p.getString("base")))
   throw new IOException("Другой проект или версия");
  org.json.JSONArray edits=p.getJSONArray("edits");
  if(edits.length()>256)throw new IOException("Слишком много замен");
  for(int n=0;n<edits.length();n++){
   org.json.JSONObject e=edits.getJSONObject(n);
   String old=e.getString("old"); int pos=src.indexOf(old);
   if(old.isEmpty()||pos<0||src.lastIndexOf(old)!=pos)throw new IOException("Неоднозначная замена "+n);
   src=src.substring(0,pos)+e.getString("new")+src.substring(pos+old.length());
   if(src.length()>131072)throw new IOException("Превышен размер проекта");
  }
  if(!digest(src).equals(p.getString("target")))throw new IOException("Ошибка контрольной суммы");
  return src;
 }
 String sample="function frame(t)\n  sphere(math.sin(t)*1.5, 1, 5, 1)\n  sphere(-2, .6, 4, .6)\n  label(2, 3, 'ASCII ENGINE')\nend";
 public void onCreate(Bundle b){super.onCreate(b);cols=getPreferences(0).getInt("cols",96);limit=getPreferences(0).getInt("limit",30);home();}
 void page(String title){
  ScrollView s=new ScrollView(this);s.setFitsSystemWindows(true);
  list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);list.setPadding(32,64,32,64);
  s.addView(list);setContentView(s);
  TextView h=new TextView(this);h.setText(title);h.setTextSize(24);h.setTextColor(0xff83e6cf);list.addView(h);
 }
 void button(String t,Runnable r){
  Button b=new Button(this);b.setAllCaps(false);b.setText(t);list.addView(b);
  b.setOnClickListener(v->{try{r.run();}catch(Exception e){error(e);}});
 }
 void error(Exception e){new AlertDialog.Builder(this).setMessage(e.toString()).setPositiveButton("OK",null).show();}
 void home(){
  stage=null;project=null;code=null;page("ASCII ENGINE   /   0.1");
  button("GPU • Ландшафт и освещение",()->startActivity(new Intent(this,Landscape.class)));
  button("Полигон • движение слева, обзор справа",()->play(sample));
  button("Создать проект",()->{
   EditText n=new EditText(this);
   new AlertDialog.Builder(this).setTitle("Название").setView(n).setPositiveButton("Создать",(d,i)->{
    String a=n.getText().toString().trim();
    if(!a.matches("[а-яА-ЯёЁa-zA-Z0-9 _-]{1,48}")){error(new Exception("Недопустимое имя"));return;}
    File f=new File(getFilesDir(),a+".lua");
    try{Files.write(f.toPath(),sample.getBytes("UTF-8"),StandardOpenOption.CREATE_NEW);edit(f);}catch(Exception e){error(e);}
   }).show();
  });
  button("Предел кадров: "+limit+" FPS",()->{limit=limit==30?60:limit==60?20:30;getPreferences(0).edit().putInt("limit",limit).apply();home();});
  button("Сетка: "+cols+" столбцов",()->{cols=cols==96?144:cols==144?64:96;getPreferences(0).edit().putInt("cols",cols).apply();home();});
  for(File f:getFilesDir().listFiles())if(f.getName().endsWith(".lua"))button(f.getName(),()->edit(f));
 }
 void edit(File f){
  project=f;page(f.getName());
  code=new EditText(this);code.setTypeface(Typeface.MONOSPACE);code.setGravity(Gravity.TOP);code.setMinLines(12);code.setTextSize(14);list.addView(code);
  try{code.setText(new String(Files.readAllBytes(f.toPath()),"UTF-8"));}catch(Exception e){error(e);return;}
  button("Запуск 3D • GPU",()->{
   String src=code.getText().toString();
   if(src.length()>131072)throw new IllegalArgumentException("Лимит 128 К");
   startActivity(new Intent(this,Landscape.class).putExtra("script",src));
  });
  button("Шаблон 3D • вставить в редактор",()->new AlertDialog.Builder(this).setMessage("Заменить текст редактора?").setPositiveButton("Да",(d,i)->code.setText(Scene.EXAMPLE)).setNegativeButton("Нет",null).show());
  button("Запуск без сохранения",()->play(code.getText().toString()));
  button("Сохранить",()->save(code.getText().toString()));
  button("Вернуть предыдущий текст в редактор",()->{
   try{code.setText(new String(Files.readAllBytes(Paths.get(f+".bak")),"UTF-8"));}catch(Exception e){error(e);}
  });
  button("Открыть Lua / .patch вместо текста",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"),1));
  button("Экспорт",()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").putExtra(Intent.EXTRA_TITLE,f.getName()),2));
  button("В библиотеку",this::onBackPressed);
 }
 void save(String s){
  try{
   byte[] data=s.getBytes("UTF-8");if(data.length>131072)throw new IOException("Лимит 128 КиБ");
   java.nio.file.Path p=project.toPath(),tmp=Paths.get(project+".tmp");
   Files.write(tmp,data);Files.copy(p,Paths.get(project+".bak"),StandardCopyOption.REPLACE_EXISTING);
   Files.move(tmp,p,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   Toast.makeText(this,"Сохранено",Toast.LENGTH_SHORT).show();
  }catch(Exception e){error(e);}
 }
 protected void onActivityResult(int r,int c,Intent i){
  if(c!=RESULT_OK||i==null||code==null)return;
  try{
   if(r==2){try(OutputStream o=getContentResolver().openOutputStream(i.getData(),"wt")){o.write(code.getText().toString().getBytes("UTF-8"));}return;}
   try(InputStream in=getContentResolver().openInputStream(i.getData())){
    ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int k;
    while((k=in.read(b))!=-1){if(out.size()+k>131072)throw new IOException("Слишком большой файл");out.write(b,0,k);}
    String s=applyPatch(code.getText().toString(),out.toString("UTF-8"));
    new AlertDialog.Builder(this).setMessage("Заменить текст? Запускайте только доверенный код.").setPositiveButton("Заменить",(d,j)->code.setText(s)).setNegativeButton("Нет",null).show();
   }
  }catch(Exception e){error(e);}
 }
 View previous;
 void play(String s){
  previous=(View)list.getParent();Stage v=new Stage(s);stage=v;setContentView(v);
 }
 public void onBackPressed(){
  if(stage!=null){stage=null;setContentView(previous);previous=null;}
  else if(project!=null)new AlertDialog.Builder(this).setMessage("Выйти без сохранения изменений?").setPositiveButton("Выйти",(d,i)->home()).setNegativeButton("Нет",null).show();
  else finish();
 }
 class Stage extends View {
  Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
  LuaValue frame;
  int budget;
  public void onWindowFocusChanged(boolean focused){
   super.onWindowFocusChanged(focused);
   if(!focused){left=right=-1;dx=dy=0;}
  }
  float[][] balls=new float[64][4];
  int count,w,h,left=-1,right=-1,frames,fps;
  float x,z,yaw,pitch,ax,ay,dx,dy,lastX,lastY;
  long start=System.nanoTime(),last=start,stamp=start;
  char[] grid;
  Stage(String src){
   super(Main.this);ink.setTypeface(Typeface.MONOSPACE);ink.setColor(0xffd0ece6);
   Globals g=new Globals();g.load(new BaseLib());g.load(new PackageLib());g.load(new MathLib());g.load(new StringLib());g.load(new TableLib());
   for(String k:new String[]{"require","loadfile","dofile","load","print"})g.set(k,LuaValue.NIL);
   g.load(new DebugLib(){
    public void onInstruction(int pc, LuaValue value, int top){
     if(--budget<0)throw new LuaError("Лимит инструкций Lua");
     super.onInstruction(pc,value,top);
    }
   });
   for(String k:new String[]{"debug","package","pcall","xpcall","collectgarbage"})g.set(k,LuaValue.NIL);
   budget=100000;
   LuaC.install(g);
   g.set("camera",new VarArgFunction(){public Varargs invoke(Varargs args){
    return LuaValue.varargsOf(new LuaValue[]{valueOf(x),valueOf(z),valueOf(yaw),valueOf(pitch)});
   }});
   g.set("screen",new VarArgFunction(){public Varargs invoke(Varargs args){
    return LuaValue.varargsOf(new LuaValue[]{valueOf(w),valueOf(h)});
   }});
   g.set("sphere",new VarArgFunction(){public Varargs invoke(Varargs a){
    if(count<64){for(int j=0;j<4;j++)balls[count][j]=(float)a.checkdouble(j+1);count++;}return NONE;
   }});
   g.set("label",new ThreeArgFunction(){public LuaValue call(LuaValue a,LuaValue b,LuaValue c){
    int u=a.checkint(),v=b.checkint();String s=c.checkjstring();
    if(grid!=null&&v>=0&&v<h&&u>=0&&u<w)s.getChars(0,Math.min(w-u,s.length()),grid,v*w+u);return NIL;
   }});
   g.load(src,"main").call();frame=g.get("frame").checkfunction();
  }
  public boolean onTouchEvent(MotionEvent e){
   int a=e.getActionMasked(),i=e.getActionIndex(),id=e.getPointerId(i);
   float u=e.getX(i),v=e.getY(i);
   if(a==0||a==5){if(u<getWidth()/2){left=id;ax=u;ay=v;}else{right=id;lastX=u;lastY=v;}}
   if(a==2)for(int j=0;j<e.getPointerCount();j++){
    int p=e.getPointerId(j);u=e.getX(j);v=e.getY(j);
    if(p==left){dx=Math.max(-1,Math.min(1,(u-ax)/160));dy=Math.max(-1,Math.min(1,(ay-v)/160));}
    if(p==right){yaw+=(u-lastX)*.004f;pitch=Math.max(-1,Math.min(1,pitch+(v-lastY)*.003f));lastX=u;lastY=v;}
   }
   if(a==1||a==6||a==3){if(id==left||a==3){left=-1;dx=dy=0;}if(id==right||a==3)right=-1;}
   return true;
  }
  boolean clear(float px,float pz){
   for(int k=0;k<count;k++){
    float[] f=balls[k];float r=f[3]+.28f;
    float a=px-f[0],b=pz-f[2],y=Math.max(0,Math.max(.28f-f[1],f[1]-1.55f));
    if(a*a+b*b+y*y<r*r && a*a+b*b<(x-f[0])*(x-f[0])+(z-f[2])*(z-f[2]))return false;
   }
   return true;
  }
  protected void onDraw(Canvas c){
   if(stage!=this)return;
   long now=System.nanoTime();float dt=Math.min(.05f,(now-last)*1e-9f);last=now;
   if(now-stamp>=1000000000L){fps=frames;frames=0;stamp=now;}frames++;
   w=cols;float cell=getWidth()/(float)w;h=Math.max(1,(int)(getHeight()/(2*cell)));
   if(grid==null||grid.length!=w*h)grid=new char[w*h];
   java.util.Arrays.fill(grid,'\0');count=0;
   budget=50000;try{frame.call(LuaValue.valueOf((now-start)*1e-9),LuaValue.valueOf(dt));}catch(Exception e){post(()->{if(stage==this){Main.this.onBackPressed();error(e);}});return;}
   double s=Math.sin(yaw),q=Math.cos(yaw);
   double step=3*dt/Math.max(1,Math.sqrt(dx*dx+dy*dy));
   float nx=x+(float)(step*(dx*q+dy*s)),nz=z+(float)(step*(dy*q-dx*s));
   if(clear(nx,z))x=nx;
   if(clear(x,nz))z=nz;
   String ramp=" .:;-~=+!*ox%#@";
   for(int j=0;j<h;j++)for(int i=0;i<w;i++){
    if(grid[j*w+i]!=0)continue;
    double u=(i-w*.5)/w*1.6,v=(h*.5-j)/w*3.2+pitch;
    double a=s+u*q,b=q-u*s,m=1+u*u+v*v,t=v<0?-1.6/v:1e6;
    double l=v>=0?.18:.12+(((int)Math.floor(x+a*t)^(int)Math.floor(z+b*t))&1)*.25/(1+t*.1);
    for(int k=0;k<count;k++){
     float[] f=balls[k];double X=f[0]-x,Y=f[1]-1.6,Z=f[2]-z,r=f[3],p=X*a+Y*v+Z*b,D=p*p-m*(X*X+Y*Y+Z*Z-r*r);
     if(D<0||r<=0)continue;
     double d=(p-Math.sqrt(D))/m;
     if(d>.01&&d<t){t=d;l=.24+.74*Math.max(0,((d*v-Y)*.8-(d*a-X)*.48-(d*b-Z)*.35)/r);}
    }
    grid[j*w+i]=ramp.charAt(Math.min(14,(int)(l*14)));
   }
   c.drawColor(0xff080d11);ink.setTextSize(16);ink.setTextSize(16*cell/ink.measureText("M"));
   for(int j=0;j<h;j++)c.drawText(grid,j*w,w,0,(j+.83f)*cell*2,ink);
   ink.setTextSize(32);c.drawText(fps+" FPS",24,getHeight()-96,ink);postInvalidateDelayed(Math.max(0L,(1000000000L/limit-(System.nanoTime()-now))/1000000L));
  }
 }
}
