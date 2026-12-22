package com.saas.core;
import  com.sun.net.httpserver.HttpServer;
import  com.sun.net.httpserver.HttpExchange;
import  com.sun.net.httpserver.HttpHandler;


import  javax.crypto.Mac;
import  javax.crypto.spec.SecretKeySpec;
import  java.io.IOException;
import  java.nio.charset.StandardCharsets;
import  java.net.InetSocketAddress;
import  java.io.InputStream;
import  java.io.OutputStream;
import  org.json.JSONObject;

import java.util.HexFormat;
import  java.util.concurrent.ExecutorService;
import  java.util.concurrent.Executors;
import  java.security.MessageDigest;

public  class Tracking  {
    private  static  final String EASYPOSTWEBHOOK = "YOUR WEBHOOK KEY ";
public static void main(String[] args) throws IOException {
    
    HttpServer server =  HttpServer.create(new InetSocketAddress(8080), 0);

ExecutorService VirtualExcecutors =  Executors.newVirtualThreadPerTaskExecutor();
             server.setExecutor(VirtualExcecutors);
             
             

server.createContext("/api/v1/webhooks/tracking", new EasyPostHandler());
System.out.println(" on Port 8080");
server.start();

}
static  class  EasyPostHandler  implements  HttpHandler {
    @Override 
    public  void  handle(HttpExchange exchange)throws IOException  {
if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())){
    exchange.sendResponseHeaders(401,-1);

    return ;
}
String signature = exchange.getRequestHeaders().getFirst("X-Easy-Post Signature ");

InputStream stream = exchange.getRequestBody();
 byte [] rawpayloadbyte = stream.readAllBytes();


 String response = "200 0K";


 exchange.sendResponseHeaders(200, response.getBytes().length);
 try
 (OutputStream os = exchange.getResponseBody()){
os.write(response.getBytes());
 }

processTracking(rawpayloadbyte , signature);

    }
    
    private  void  processTracking(byte []rawpayloadbyte , String sinagture){

        if (sinagture == null  || !isEasyPostSignaturevalid (rawpayloadbyte ,sinagture ,EASYPOSTWEBHOOK)) {
            System.err.println("Problem with the verification ");
            return ;   
        }
        System.out.println("Verfied signatured processing its Payload");
        try{
            String payloadstr = new  String(rawpayloadbyte, StandardCharsets.UTF_8);

            JSONObject eventObject = new JSONObject(payloadstr);

            if (eventObject.has("result")) {
            JSONObject tracker = eventObject.getJSONObject("result");               
            String id = tracker.optString("id");
            String trackingCode = tracker.optString("tracking_code");
            String status = tracker.optString("status","UNKNOWN");
            String statusDetail = tracker.optString("statusDetail","NoDetailsprovided ");


            System.out.println("-------------------------------------------------------------------------");
            System.out.println("       LIVE ECOMMERCE  TRACKING UPDATE                                 ");
            System.out.println("Customer ID :"+ id.toLowerCase());
            System.out.println("tracking code :"+trackingCode.toUpperCase());
            System.out.println("Current Status:"+ status.toUpperCase());
            System.out.println("Tracking detail:"+statusDetail.toUpperCase());
            System.out.println("-----------------------------------------------------------------------------");
            
            }else{
                System.out.println("recieved another information "+ eventObject .optString("description"));
            }
        }
        catch(Exception e ){
            System.out.println("error check your tracking code base "+e.getLocalizedMessage());
        }
    }
    private  boolean isEasyPostSignaturevalid (byte[]rawbytes , String Signature , String Secret){
try{
    Mac Sha256HMAC = Mac.getInstance("HmacSHA256");
    SecretKeySpec secretKey = new SecretKeySpec( Secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256");
    Sha256HMAC.init(secretKey);
    byte [] rawHash = Sha256HMAC.doFinal(rawbytes);

    String computedSignature  = HexFormat.of().formatHex(rawHash);
    return computedSignature.equalsIgnoreCase(Signature);
} 
catch(Exception   e){

    return false;
}

}
}
}
