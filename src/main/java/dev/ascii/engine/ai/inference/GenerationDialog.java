package dev.ascii.engine.ai.inference;
import android.app.*;
import android.content.*;
import android.widget.*;
import java.io.File;
public final class GenerationDialog {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("ai.generation",0);}
    static int[] values(Context c,int i){return Generation.read(prefs(c).getString("v"+i,""),i);}
    static int[] current(Context c){return values(c,prefs(c).getInt("selected",0));}
    public static void show(Activity a){
        String key=a.getSharedPreferences("ai.models",0).getString("default","");
        new Thread(()->{
            boolean thinking=key.matches("[a-f0-9]{64}")&&new ModelInfo(new File(a.getFilesDir(),"ai/models/"+key)).arch.startsWith("qwen35");
            a.runOnUiThread(()->{
                if(a.isDestroyed()||a.isFinishing())return;
                new AlertDialog.Builder(a).setTitle("Профиль генерации").setSingleChoiceItems(Generation.names,prefs(a).getInt("selected",0),
                    (dlg,i)->{dlg.dismiss();edit(a,i,thinking);}).show();
            });
        }).start();
    }
    static void edit(Activity a,int index,boolean thinking){
        ScrollView root=new ScrollView(a);
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(36,12,36,12);root.addView(form);
        String[] names={"Температура × 100 (0 = жадный выбор)","Top-K (0 = выкл.)","Top-P, %","Min-P, %","Штраф повторов × 100","Контекст, токены","Максимум ответа","Потоки CPU","Размер пакета"};
        EditText[] fields=new EditText[9];int[] v=values(a,index);
        for(int i=0;i<9;i++){
            TextView label=new TextView(a);label.setText(names[i]+" · "+Generation.min[i]+"–"+Generation.max[i]);form.addView(label);
            fields[i]=new EditText(a);fields[i].setInputType(2);fields[i].setText(""+v[i]);form.addView(fields[i]);
        }
        CheckBox think=new CheckBox(a);think.setText("Рассуждение · Qwen3.5");think.setEnabled(thinking);think.setChecked(thinking&&v[9]==1);form.addView(think);
        CheckBox gpu=new CheckBox(a);gpu.setEnabled(false);gpu.setText("GPU недоступен · сборка CPU");form.addView(gpu);
        AlertDialog dlg=new AlertDialog.Builder(a).setTitle(Generation.names[index]).setView(root)
            .setPositiveButton("Применить",null).setNegativeButton("Отмена",null).setNeutralButton("Сброс",null).show();
        dlg.getButton(-3).setOnClickListener(x->{for(int i=0;i<9;i++)fields[i].setText(""+Generation.defaults[index][i]);think.setChecked(false);});
        dlg.getButton(-1).setOnClickListener(x->{
            for(int i=0;i<9;i++){
                try{v[i]=Integer.parseInt(fields[i].getText().toString());}catch(NumberFormatException e){v[i]=-1;}
                if(v[i]<Generation.min[i]||v[i]>Generation.max[i]){fields[i].setError("Вне диапазона");fields[i].requestFocus();return;}
            }
            v[9]=think.isChecked()?1:0;
            if(!Generation.valid(v)){fields[6].setError("Оставьте место для запроса");fields[6].requestFocus();return;}
            prefs(a).edit().putString("v"+index,Generation.encode(v)).putInt("selected",index).apply();dlg.dismiss();
        });
    }
}
