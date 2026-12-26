package org.askar.teacherlab;
import org.json.*;
import java.util.*;
import java.nio.file.*;
import static java.nio.charset.StandardCharsets.UTF_8;
class LessonCheck {
    static void check(boolean test){if(!test)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        check(new HashSet<>(Arrays.asList(Lesson.FREE)).size()==5);
        for(String m:Lesson.FREE)check(m.endsWith(":free"));
        int[] scores={0,-1,0,2,0};
        check(Lesson.choose(scores,-1)==3&&Lesson.choose(scores,3)==0);
        String prompt=Lesson.brief("قانون أوم",3,false);
        check(prompt.contains("High school")&&prompt.contains("I=V/R"));
        JSONArray a=new JSONArray();
        for(int i=1;i<=5;i++)a.put(new JSONObject().put("q",i+" + 1").put("choices",new JSONArray().put(""+i).put(""+(i+1)).put(""+(i+2))).put("correct",1).put("why","</script><script>window.injected=true</script>"));
        String template=new String(Files.readAllBytes(Paths.get("assets/game.txt")),UTF_8);
        String game=Lesson.game(a.toString(),template);
        check(!game.contains("</script><script>"));
        Lesson.validate(game);
        if(args.length>0)Files.write(Paths.get(args[0]),game.getBytes(UTF_8));
        a.getJSONObject(0).getJSONArray("choices").put(0,"2");
        try{Lesson.game(a.toString(),template);throw new AssertionError();}catch(Accounts.Notice ok){}
        try{Lesson.game("[]",template);throw new AssertionError();}catch(Accounts.Notice ok){}
        try{Lesson.validate("<script>bad");throw new AssertionError();}catch(Accounts.Notice ok){}
        System.out.println("PASS: model selection, briefing, safe game, invalid replies");
    }
}
