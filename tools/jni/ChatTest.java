package dev.ascii.engine.ai.inference;
public class ChatTest {
    public static void main(String[] args){
        String source="  local x = 'Привет'\n\n";
        for(String end:new String[]{"","~~~\nОтвет"}){
            StringBuilder result=new StringBuilder();
            ChatMarkup.parse(("Текст\n~~~lua\n"+source+end).replace('~',(char)96),
                (part,code)->{if(code)result.append(part);});
            if(!result.toString().equals(source))throw new AssertionError();
        }
        System.out.println("Chat code extraction OK");
    }
}
