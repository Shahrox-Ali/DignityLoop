package com.example.myapplication;

import android.app.Application;

import com.example.myapplication.data.Db;
import com.example.myapplication.util.Async;

/** Opens the first online database connection early so the first screen loads faster. */
public class DignityLoopApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        Async.background(() -> Db.query(c -> null));
    }
}
