package dev.ascii.engine;

import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.regex.*;

public final class CodeEditor extends EditText {
    private static final Pattern TOKENS=Pattern.compile("(--[^\n]*|'(?:\\\\.|[^'\\n])*'|\"(?:\\\\.|[^\"\\n])*\"|\\b(?:and|break|do|else|elseif|end|false|for|function|if|in|local|nil|not|or|repeat|return|then|true|until|while)\\b|\\b[0-9]+(?:\\.[0-9]+)?\\b)");
    private final ArrayDeque<String> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private boolean internal; private Runnable highlight; private final Paint gutter=new Paint(Paint.ANTI_ALIAS_FLAG);
    public CodeEditor(Context c){
        super(c);setTypeface(Typeface.MONOSPACE);setTextSize(15);setGravity(Gravity.TOP|Gravity.START);
        setTextColor(0xffe1e4e9);setBackgroundColor(0xff15171b);setPadding(55,12,12,12);
        setHorizontallyScrolling(true);setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        gutter.setTypeface(Typeface.MONOSPACE);gutter.setTextSize(23);gutter.setColor(0xff78808d);
        addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){
                if(!internal){undo.addLast(s.toString());while(undo.size()>60)undo.removeFirst();redo.clear();}
            }
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable e){
                if(highlight!=null)removeCallbacks(highlight);
                highlight=()->colorize();postDelayed(highlight,220);
                if(changed!=null&&!internal)changed.run();
            }
        });
    }
    public Runnable changed;
    public Runnable cursorChanged;
    public String cursorPosition(){
        Layout l=getLayout();int offset=Math.max(0,getSelectionStart());
        if(l==null)return "Строка 1 · столбец 1";
        int line=l.getLineForOffset(Math.min(offset,length()));
        return "Строка "+(line+1)+" · столбец "+(offset-l.getLineStart(line)+1);
    }
    public void replaceAll(String text){
        internal=true;setText(text);setSelection(0);undo.clear();redo.clear();internal=false;colorize();
    }
    private void colorize(){
        Editable e=getText();if(e==null)return;
        internal=true;
        for(ForegroundColorSpan s:e.getSpans(0,e.length(),ForegroundColorSpan.class))e.removeSpan(s);
        Matcher m=TOKENS.matcher(e.toString());
        while(m.find()){
            String t=m.group();int color=t.startsWith("--")?0xff768773:t.startsWith("'")||t.startsWith("\"")?0xffa4c88b:Character.isDigit(t.charAt(0))?0xffd5a477:0xffba9cde;
            e.setSpan(new ForegroundColorSpan(color),m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }internal=false;
    }
    public void undo(){if(undo.isEmpty())return;redo.addLast(getText().toString());restore(undo.removeLast());}
    public void redo(){if(redo.isEmpty())return;undo.addLast(getText().toString());restore(redo.removeLast());}
    private void restore(String s){internal=true;setText(s);setSelection(length());internal=false;colorize();if(changed!=null)changed.run();}
    public void insert(String s){
        int a=Math.max(0,getSelectionStart()),b=Math.max(0,getSelectionEnd());
        if(a>b){int t=a;a=b;b=t;}
        Editable e=getText();
        if(s.length()==1&&a==b&&")]}\"'".indexOf(s.charAt(0))>=0&&a<e.length()&&e.charAt(a)==s.charAt(0)){
            setSelection(a+1);return;
        }
        String pair=s.equals("(")?")":s.equals("[")?"]":s.equals("{")?"}":s.equals("'")?"'":s.equals("\"")?"\"":"";
        String selected=e.subSequence(a,b).toString();
        if(!pair.isEmpty()){
            e.replace(a,b,s+selected+pair);
            if(selected.isEmpty())setSelection(a+s.length());
            else setSelection(a+s.length(),a+s.length()+selected.length());
        }else{e.replace(a,b,s);setSelection(a+s.length());}
    }
    private boolean deletePair(){
        int a=getSelectionStart(),b=getSelectionEnd();Editable e=getText();
        if(a<=0||a!=b||a>=e.length())return false;
        int n="([{\"'".indexOf(e.charAt(a-1));
        if(n<0||")]}\"'".charAt(n)!=e.charAt(a))return false;
        e.delete(a-1,a+1);setSelection(a-1);return true;
    }
    public void find(String q,boolean replace,String replacement){
        if(q.isEmpty())return;
        if(replace){String s=getText().toString();restore(s.replace(q,replacement));return;}
        int p=getText().toString().indexOf(q,Math.max(0,getSelectionEnd()));
        if(p<0)p=getText().toString().indexOf(q);if(p>=0)setSelection(p,p+q.length());
    }
    public void line(int n){Layout l=getLayout();if(l!=null&&n>0&&n<=l.getLineCount())setSelection(l.getLineStart(n-1));}
    private final BackgroundColorSpan[] brackets=new BackgroundColorSpan[2];
    @Override protected void onSelectionChanged(int start,int end){
        super.onSelectionChanged(start,end);
        if(cursorChanged!=null)cursorChanged.run();
        Editable e=getText();if(e==null||brackets==null)return;
        for(int i=0;i<2;i++)if(brackets[i]!=null){e.removeSpan(brackets[i]);brackets[i]=null;}
        if(start!=end||start<0)return;String s=e.toString(),opens="([{",closes=")]}";
        int at=start>0&&"()[]{}".indexOf(s.charAt(start-1))>=0?start-1:start;
        if(at>=s.length())return;char ch=s.charAt(at);int k=opens.indexOf(ch),dir=1;
        if(k<0){k=closes.indexOf(ch);dir=-1;}if(k<0)return;
        char target=dir>0?closes.charAt(k):opens.charAt(k);int depth=0;
        for(int i=at;i>=0&&i<s.length();i+=dir){
            char v=s.charAt(i);if(v==ch)depth++;else if(v==target&&--depth==0){
                brackets[0]=new BackgroundColorSpan(0xff46645d);brackets[1]=new BackgroundColorSpan(0xff46645d);
                e.setSpan(brackets[0],at,at+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                e.setSpan(brackets[1],i,i+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);break;
            }
        }
    }
    @Override public android.view.inputmethod.InputConnection onCreateInputConnection(android.view.inputmethod.EditorInfo info){
        android.view.inputmethod.InputConnection base=super.onCreateInputConnection(info);
        if(base==null)return null;
        return new android.view.inputmethod.InputConnectionWrapper(base,false){
            @Override public boolean deleteSurroundingText(int before,int after){
                if(before==1&&after==0&&deletePair())return true;
                return super.deleteSurroundingText(before,after);
            }
            @Override public boolean commitText(CharSequence text,int cursor){
                if(text!=null&&"\n".contentEquals(text)){newline();return true;}
                if(text!=null&&text.length()==1&&"()[]{}\"'".indexOf(text.charAt(0))>=0){insert(text.toString());return true;}
                return super.commitText(text,cursor);
            }
        };
    }
    private void newline(){
        int p=Math.max(0,getSelectionStart());String s=getText().toString();
        int start=s.lastIndexOf('\n',Math.max(0,p-1))+1,end=start;
        while(end<p&&(s.charAt(end)==' '||s.charAt(end)=='\t'))end++;
        String indent=s.substring(start,end),before=s.substring(start,p).trim();
        if(before.endsWith("then")||before.endsWith("do")||before.endsWith("function()"))indent+="  ";
        insert("\n"+indent);
    }
    @Override public boolean onKeyDown(int key,KeyEvent e){
        if(key==KeyEvent.KEYCODE_DEL&&deletePair())return true;
        if(key==KeyEvent.KEYCODE_ENTER && getSelectionStart()>=0){newline();return true;}
        return super.onKeyDown(key,e);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);Layout l=getLayout();if(l==null)return;
        c.save();c.translate(getScrollX(),0);
        int first=l.getLineForVertical(Math.max(0,getScrollY())),last=l.getLineForVertical(Math.max(0,getScrollY()+getHeight()));
        for(int i=first;i<=last;i++)c.drawText(""+(i+1),5,getExtendedPaddingTop()+l.getLineBaseline(i),gutter);
        c.restore();
    }
}
