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
        require(new JSONObject(body).getString("model").equals("openrouter/free"));
        return "{\"choices\":[{\"message\":{\"content\":\"<button>test</button>\"}}]}";
    }
    void test()throws Exception{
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
    public static void main(String[] args)throws Exception{new Check().test();}
}
