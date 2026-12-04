package com.jk.modelypilot;

import android.content.Context;
import android.net.Uri;
import android.util.Base64;
import org.json.JSONObject;
import org.json.JSONArray;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.net.*;
import java.util.*;

public final class TeslaBridge {
    public static final String REDIRECT="com.jk.modelypilot.connected:/oauth";
    private static final String DISCOVERY="https://api.teslemetry.com/.well-known/oauth-authorization-server";
    private static final String API="https://api.teslemetry.com";
    private static final SecureRandom RNG=new SecureRandom();
    private TeslaBridge(){}

    private static JSONObject request(String method,String url,String bearer,String form,JSONObject json) throws Exception{
        URL u=new URL(url);
        if(!"https".equalsIgnoreCase(u.getProtocol()) || (!u.getHost().equals("api.teslemetry.com") && !u.getHost().equals("teslemetry.com")))
            throw new SecurityException("허용되지 않은 연결 서버");
        HttpURLConnection c=(HttpURLConnection)u.openConnection();
        c.setRequestMethod(method);c.setConnectTimeout(12000);c.setReadTimeout(20000);
        c.setRequestProperty("Accept","application/json");
        if(bearer!=null&&!bearer.isEmpty())c.setRequestProperty("Authorization","Bearer "+bearer);
        if(form!=null||json!=null){
            c.setDoOutput(true); c.setRequestProperty("Content-Type", form!=null?"application/x-www-form-urlencoded":"application/json");
            byte[] b=(form!=null?form:json.toString()).getBytes(StandardCharsets.UTF_8);
            try(OutputStream out=c.getOutputStream()){out.write(b);}
        }
        int status=c.getResponseCode();
        InputStream s=status>=200&&status<300?c.getInputStream():c.getErrorStream();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        if(s!=null)try(InputStream in=s){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){bytes.write(buf,0,n);if(bytes.size()>1024*1024)throw new IOException("서버 응답 초과");}}
        c.disconnect();
        String raw=new String(bytes.toByteArray(),StandardCharsets.UTF_8);
        if(status<200||status>=300)throw new IOException("서버 HTTP "+status+": "+raw.substring(0,Math.min(250,raw.length())));
        return raw.trim().startsWith("{")?new JSONObject(raw):new JSONObject().put("items",new JSONArray(raw));
    }
    private static String form(String... pairs){
        StringJoiner join=new StringJoiner("&");
        for(int i=0;i<pairs.length;i+=2)try{join.add(URLEncoder.encode(pairs[i],"UTF-8")+"="+URLEncoder.encode(pairs[i+1],"UTF-8"));}catch(Exception ignored){}
        return join.toString();
    }
    private static String random(){
        byte[] r=new byte[32];RNG.nextBytes(r);return Base64.encodeToString(r,Base64.NO_WRAP|Base64.NO_PADDING|Base64.URL_SAFE);
    }
    private static String challenge(String verifier)throws Exception{
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
        return Base64.encodeToString(hash,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
    }
    private static JSONObject metadata()throws Exception{return request("GET",DISCOVERY,null,null,null);}
    private static String endpoint(JSONObject m,String key)throws Exception{
        String v=m.optString(key,"");
        if(!v.startsWith("https://api.teslemetry.com/"))throw new IOException("OAuth "+key+"가 설정되지 않았습니다");
        return v;
    }
    /** Must be called off main thread. Register native public client; PKCE prevents code interception. */
    public static String begin(Context c)throws Exception{
        JSONObject meta=metadata();
        String registration=endpoint(meta,"registration_endpoint");
        String client=TelsaSaved(c,"client");
        if(client.isEmpty()){
            JSONObject req=new JSONObject();
            req.put("client_name","JK Model Y Pilot (private Android)");
            req.put("redirect_uris",new JSONArray().put(REDIRECT));
            req.put("token_endpoint_auth_method","none");
            req.put("grant_types",new JSONArray().put("authorization_code").put("refresh_token"));
            req.put("response_types",new JSONArray().put("code"));
            JSONObject registered=request("POST",registration,null,null,req);
            client=registered.optString("client_id","");
            if(client.isEmpty())throw new IOException("OAuth 클라이언트 등록 실패");
            TeslaVault.put(c,"client",client);
        }
        String verifier=random(),state=random();
        TeslaVault.put(c,"verifier",verifier);
        TeslaVault.put(c,"state",state);
        String auth=endpoint(meta,"authorization_endpoint");
        return auth+"?"+form("response_type","code","client_id",client,"redirect_uri",REDIRECT,
                "code_challenge",challenge(verifier),"code_challenge_method","S256","state",state);
    }
    private static String TelsaSaved(Context c,String k){return TeslaVault.get(c,k);}
    /** State must be checked before exchanging code. */
    public static void callback(Context c,Uri uri)throws Exception{
        String expected=TeslaVault.get(c,"state");
        if(expected.isEmpty()||!expected.equals(uri.getQueryParameter("state")))
            throw new SecurityException("인증 상태 불일치 - 다시 연결하세요");
        String error=uri.getQueryParameter("error");
        if(error!=null&&!error.isEmpty())throw new IOException("인증 취소: "+error);
        String code=uri.getQueryParameter("code");
        if(code==null||code.isEmpty())throw new IOException("인증코드를 받지 못했습니다");
        String verifier=TeslaVault.get(c,"verifier"),client=TeslaVault.get(c,"client");
        if(verifier.isEmpty()||client.isEmpty())throw new IOException("PKCE 인증 설정이 없습니다");
        String tokenUrl=endpoint(metadata(),"token_endpoint");
        JSONObject t=request("POST",tokenUrl,null,form("grant_type","authorization_code",
            "code",code,"client_id",client,"redirect_uri",REDIRECT,"code_verifier",verifier),null);
        saveToken(c,t);
        TeslaVault.put(c,"state","");
        TeslaVault.put(c,"verifier","");
    }
    private static void saveToken(Context c,JSONObject t)throws Exception{
        String access=t.optString("access_token","");
        if(access.isEmpty())throw new IOException("액세스 토큰 누락");
        TeslaVault.put(c,"access",access);
        if(t.has("refresh_token"))TeslaVault.put(c,"refresh",t.getString("refresh_token"));
        long expiry=System.currentTimeMillis()+Math.max(60,t.optLong("expires_in",3600)-90)*1000L;
        c.getSharedPreferences("pilot",Context.MODE_PRIVATE).edit().putLong("tesla_expiry",expiry).apply();
    }
    private static synchronized String token(Context c)throws Exception{
        String access=TeslaVault.get(c,"access");
        if(access.isEmpty())throw new SecurityException("차량 계정이 연결되지 않았습니다");
        long expiry=c.getSharedPreferences("pilot",Context.MODE_PRIVATE).getLong("tesla_expiry",0);
        if(System.currentTimeMillis()<expiry)return access;
        String refresh=TeslaVault.get(c,"refresh");
        if(refresh.isEmpty())throw new IOException("인증이 만료되었습니다. 재연결하세요");
        String url=endpoint(metadata(),"token_endpoint");
        JSONObject t=request("POST",url,null,form("grant_type","refresh_token",
             "refresh_token",refresh,"client_id",TeslaVault.get(c,"client")),null);
        saveToken(c,t);
        return TeslaVault.get(c,"access");
    }
    public static boolean connected(Context c){return !TeslaVault.get(c,"access").isEmpty();}
    public static JSONObject vehicles(Context c)throws Exception{return request("GET",API+"/api/1/vehicles",token(c),null,null);}
    private static String vin(Context c)throws Exception{
        String v=c.getSharedPreferences("pilot",Context.MODE_PRIVATE).getString("selected_tesla_vin","");
        if(!v.matches("[A-HJ-NPR-Z0-9]{17}"))throw new IOException("차량을 먼저 선택하세요");
        return v;
    }
    public static JSONObject status(Context c,boolean live)throws Exception{
        String path="vehicle_data"; // Teslemetry caches this endpoint by default
        return request("GET",API+"/api/1/vehicles/"+vin(c)+"/"+path,token(c),null,null);
    }
    public static JSONObject command(Context c,String cmd,JSONObject data)throws Exception{
        Set<String> allowed=new HashSet<>(Arrays.asList("door_lock","door_unlock","auto_conditioning_start",
          "auto_conditioning_stop","charge_start","charge_stop","charge_port_door_open","charge_port_door_close",
          "set_charge_limit","flash_lights","honk_horn","set_sentry_mode"));
        if(!allowed.contains(cmd))throw new SecurityException("지원하지 않는 명령");
        return request("POST",API+"/api/1/vehicles/"+vin(c)+"/command/"+cmd,token(c),null,
            data==null?new JSONObject():data);
    }
    public static void disconnect(Context c){
        TeslaVault.clear(c);
        c.getSharedPreferences("pilot",Context.MODE_PRIVATE).edit()
          .remove("tesla_expiry").remove("selected_tesla_vin").apply();
    }
}
