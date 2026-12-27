package org.askar.teacherlab;
import java.io.*;
import java.util.*;
import java.net.*;
import org.json.*;
import java.security.*;
import java.security.interfaces.*;
import static java.nio.charset.StandardCharsets.UTF_8;

class Check extends Accounts {
    String jwks, jwt;
    int attempts;
    String call(String url,String key,String body,boolean stream)throws Exception{
        if(url.equals(AUTH+"/.well-known/jwks.json"))return jwks;
        if(url.equals(TOKEN))return new JSONObject().put("access_token","demo").put("scope",DIRECT).put("expires_in",3600).put("id_token",jwt).toString();
        if(url.equals(OR+"/auth/keys"))return "{\"key\":\"demo\"}";
        if(url.equals(API+"/models"))return "{\"models\":[{\"visibility\":\"list\",\"slug\":\"demo\"}]}";
        require("demo".equals(key));attempts++;
        if(stream){
            require(url.equals(API+"/responses")&&!new JSONObject(body).getBoolean("store"));
            return parseStream(new BufferedReader(new StringReader("data: {\"type\":\"response.output_text.delta\",\"delta\":\"<button>test</button>\"}\n\ndata: {\"type\":\"response.completed\"}\n")));
        }
        JSONObject req=new JSONObject(body);
        require(req.getJSONArray("models").getString(0).equals(Lesson.FREE[0]));
        require(req.getJSONArray("models").getString(2).equals("openrouter/free"));
        require(req.getJSONObject("provider").getJSONObject("max_price").getInt("completion")==0);
        return "{\"choices\":[{\"message\":{\"content\":\"<button>test</button>\"}}]}";
    }
    void test()throws Exception{
        String chunk="data: "+new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("delta",new JSONObject().put("content","نص")).put("finish_reason","stop")));
        require(routerStream(new BufferedReader(new StringReader(":wait\n"+chunk+"\n"))).contains("نص"));
        try{routerStream(new BufferedReader(new StringReader("data: [DONE]\n")));throw new AssertionError();}
        catch(Notice expected){require(expected.getMessage().contains("البث"));}
        JSONObject part=new JSONObject().put("type","output_text").put("text","37");
        JSONObject message=new JSONObject().put("type","message").put("content",new JSONArray().put(part));
        JSONObject response=new JSONObject().put("output",new JSONArray().put(message));
        JSONObject evt=new JSONObject().put("response",response).put("type","response.completed");
        require(parseStream(new BufferedReader(new StringReader("data: "+evt+"\n"))).equals("37"));
        require(parts(new JSONArray().put(part).put(part)).equals("3737"));
        try{
            parseStream(new BufferedReader(new StringReader("data: {\"type\":\"response.failed\",\"code\":\"rate_limit\"}\n")));
            throw new AssertionError();
        }catch(Notice expected){require(expected.getMessage().contains("حد الاستخدام"));}

        KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048);
        KeyPair kp=gen.generateKeyPair();RSAPublicKey pub=(RSAPublicKey)kp.getPublic();
        jwks=new JSONObject().put("keys",new JSONArray().put(new JSONObject().put("kid","k").put("kty","RSA").put("n",b64(pub.getModulus().toByteArray())).put("e",b64(pub.getPublicExponent().toByteArray())))).toString();
        for(boolean chat:new boolean[]{true,false})try(Flow f=new Flow(chat,"urn:uuid:"+UUID.randomUUID(),null)){
            String header=b64("{\"alg\":\"RS256\",\"kid\":\"k\"}".getBytes(UTF_8));
            String v=header+"."+b64(new JSONObject().put("aud","issued").put("iss",AUTH).put("exp",System.currentTimeMillis()/1000+60).put("sub","test").put("nonce",f.nonce).toString().getBytes(UTF_8));
            Signature sig=Signature.getInstance("SHA256withRSA");sig.initSign(kp.getPrivate());sig.update(v.getBytes(UTF_8));jwt=v+"."+b64(sig.sign());
            try{verify(jwt,"issued","wrong");throw new AssertionError();}catch(IOException ok){}
            new Thread(()->{try{read(new URL(f.redirect+"?state="+f.state+"&code=test&client_id=issued").openStream());}catch(Exception e){throw new RuntimeException(e);}}).start();
            Map<String,String> p=f.waitCode();
            JSONObject token=exchange(f,p);
            require(generate(token,"HTML","Test").contains("<button>"));
            p.put("state","bad");try{exchange(f,p);throw new AssertionError();}catch(IOException expected){}
        }
        require(attempts==2);System.out.println("PASS: ChatGPT and OpenRouter simulated grants, loopback, state, nonce, JWT, SSE and single generation");
    }
    static class Direct extends Accounts {
        int generations,checks;
        boolean reject;
        String call(String url,String key,String body,boolean stream)throws Exception{
            require(!stream&&"test_credential_only".equals(key));
            if(body==null){
                checks++;
                if(url.equals(CF_BASE+"/user/tokens/verify"))return "{\"success\":true,\"result\":{\"status\":\"active\"}}";
                require(url.equals(GROQ_BASE+"/models"));
                return "{\"data\":[{\"id\":\""+MUSE+"\"},{\"id\":\""+GPT+"\"}]}";
            }
            generations++;
            if(reject)throw new Notice("429");
            JSONObject payload=new JSONObject(body);
            require(!body.contains(key)&&!payload.getBoolean("stream"));
            if(url.startsWith(CF_BASE)){
                require(url.equals(CF_BASE+"/accounts/0123456789abcdef0123456789abcdef/ai/v1/chat/completions"));
                require(payload.getString("model").equals("@cf/"+GPT));
                return "{\"result\":{\"response\":\"<button>Cloudflare</button>\"}}";
            }
            require(url.equals(GROQ_BASE+"/chat/completions"));
            if(payload.getString("model").equals(GPT))require("medium".equals(payload.getString("reasoning_effort")));
            else require(!payload.has("reasoning_effort"));
            return "{\"choices\":[{\"message\":{\"content\":\""+payload.getString("model")+"\"}}]}";
        }
        void runTests()throws Exception{
            JSONObject t=new JSONObject().put("service",GROQ).put("secret","test_credential_only");
            for(String m:new String[]{GPT,MUSE}){
                check(t.put("model",m));
                require(generate(t,"design","test").equals(m));
            }
            t.put("service",CF).put("account","bad/id");
            try{check(t);throw new AssertionError();}catch(Notice expected){}
            require(checks==2);
            check(t.put("account","0123456789abcdef0123456789abcdef"));
            require(generate(t,"design","test").contains("Cloudflare"));
            require(generations==3&&checks==3);
            reject=true;
            try{generate(t,"design","test");throw new AssertionError();}catch(Notice expected){}
            require(generations==4);
            require(next(GROQ,Arrays.asList(GROQ,CF)).equals(CF));
            require(next(CF,Arrays.asList(GROQ,CF)).equals(GROQ));
            require(next(CF,Collections.singletonList(GROQ)).equals(GROQ));
            require(next(CF,Collections.emptyList()).isEmpty());
            System.out.println("PASS: CF, Groq GPT-OSS and Muse, input validation, next selection, no silent retry");
        }
    }
    public static void main(String[] args)throws Exception{new Check().test();new Direct().runTests();}
}
