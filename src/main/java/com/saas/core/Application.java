package com.saas.core;

import java.io.IOException;

public class Application {
    public static void main(String[] args) {
        System.out.println("Snapstore system initializing");

        try {
            RessellerRespiratory repository = new RessellerRespiratory();
            
            PasswordService passwordService = new PasswordService();
            AunthenticationHandler authenticationHandler =
                    new AunthenticationHandler(repository, passwordService);

            HttpServerManager serverManager =
                    new HttpServerManager(authenticationHandler);
                
            int port = 8080;
            String portSetting = System.getenv("PORT");
            if (portSetting != null && !portSetting.isBlank()) {
                try { port = Integer.parseInt(portSetting.trim()); } catch (NumberFormatException ignored) { }
            }
            serverManager.start(port);
        } catch (Exception e) {
            System.err.println("Could not start Snapstore server:");
            e.printStackTrace();
        }
    }
}