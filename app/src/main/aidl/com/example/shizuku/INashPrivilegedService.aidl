package com.example.shizuku;

interface INashPrivilegedService {
    void destroy();
    String executeCommand(String command);
    String executeBatch(in String[] commands);
    String getTopActivityPackage();
    String readSystemProperty(String key);
}
