package dev.ascii.engine.ai.inference;
import java.util.regex.*;
final class ChatMarkup {
    interface Render { void add(String value,boolean code); }
    static void parse(String s,Render out){
        Matcher fence=Pattern.compile("(?m)^\u0060\u0060\u0060[^\\n]*\\n?").matcher(s);
        int start=0;
        boolean code=false;
        while(fence.find()){
            if(start<fence.start())out.add(s.substring(start,fence.start()),code);
            code=!code;
            start=fence.end();
        }
        if(start<s.length())out.add(s.substring(start),code);
    }
}
