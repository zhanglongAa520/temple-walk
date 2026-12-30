package com.yunshang.xunli;

import com.yunshang.xunli.web.WebServer;

/** Start the headless backend; the user interface runs in the browser. */
public final class Main {
    private Main() {}
    public static void main(String[] args) throws Exception {
        WebServer.main(args);
    }
}
