package dev.ascii.engine;

import java.util.*;

/** Conservative lexical discovery of literal imports and resource paths. Dynamic calls are resolved at runtime. */
public final class LuaDependencies {
    private LuaDependencies() {}
    public static final class Ref {
        public final String kind,path; public final int line;
        Ref(String kind,String path,int line){this.kind=kind;this.path=path;this.line=line;}
    }
    private static final class Token {
        String text;int line;boolean string;
        Token(String text,int line,boolean string){this.text=text;this.line=line;this.string=string;}
    }
    private static int longOpen(String s,int at){
        if(at>=s.length()||s.charAt(at)!='[')return -1;
        int i=at+1;while(i<s.length()&&s.charAt(i)=='=')i++;
        return i<s.length()&&s.charAt(i)=='['?i:-1;
    }
    public static List<Ref> scan(String s){
        List<Token> tokens=new ArrayList<>();int line=1,i=0;
        while(i<s.length()){
            char c=s.charAt(i);if(Character.isWhitespace(c)){if(c=='\n')line++;i++;continue;}
            boolean comment=c=='-'&&i+1<s.length()&&s.charAt(i+1)=='-';
            if(comment)i+=2;
            int open=longOpen(s,i);
            if(open>=0){
                String close="]"+s.substring(i+1,open)+"]";int end=s.indexOf(close,open+1);
                int stop=end<0?s.length():end+close.length();
                for(int j=i;j<stop;j++)if(s.charAt(j)=='\n')line++;
                i=stop;continue;
            }
            if(comment){while(i<s.length()&&s.charAt(i)!='\n')i++;continue;}
            if(c=='\''||c=='"'){
                int start=++i,ln=line;boolean escaped=false;
                while(i<s.length()&&s.charAt(i)!=c){
                    if(s.charAt(i)=='\\'){escaped=true;i++;if(i>=s.length())break;}
                    if(s.charAt(i)=='\n')line++;i++;
                }
                if(i<s.length()&&!escaped)tokens.add(new Token(s.substring(start,i),ln,true));
                else tokens.add(new Token("",ln,true));
                if(i<s.length())i++;continue;
            }
            int start=i++;
            if(Character.isLetter(c)||c=='_')while(i<s.length()&&(Character.isLetterOrDigit(s.charAt(i))||s.charAt(i)=='_'))i++;
            tokens.add(new Token(s.substring(start,i),line,false));
        }
        List<Ref> refs=new ArrayList<>();
        for(i=0;i<tokens.size();i++){
            Token t=tokens.get(i);if(t.string)continue;String kind=null;int j=i+1;
            if(t.text.equals("require")&&(i==0||!tokens.get(i-1).text.equals(".")))kind="module";
            else if(j+1<tokens.size()&&tokens.get(j).text.equals(".")&&!tokens.get(j+1).string){
                String call=t.text+"."+tokens.get(j+1).text;
                if(Arrays.asList("resources.read","resources.mesh","resources.texture","audio.play","scene.load").contains(call)){kind="resource";j+=2;}
            }
            if(kind==null||j>=tokens.size())continue;
            if(tokens.get(j).text.equals("(")&&!tokens.get(j).string)j++;
            if(j<tokens.size()&&tokens.get(j).string&&!tokens.get(j).text.isEmpty())refs.add(new Ref(kind,tokens.get(j).text,t.line));
        }
        return refs;
    }
}
