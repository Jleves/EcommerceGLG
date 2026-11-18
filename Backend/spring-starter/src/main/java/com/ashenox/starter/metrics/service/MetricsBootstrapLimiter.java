package com.ashenox.starter.metrics.service;

import org.springframework.stereotype.Component;
import com.ashenox.starter.shared.error.ApiErrorCode;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
public class MetricsBootstrapLimiter {
    private record Window(long minute,int count) { }
    private final Map<String,Window> windows=new HashMap<>();
    public synchronized void acquire(String address,Instant now) {
        long minute=now.getEpochSecond()/60;
        windows.entrySet().removeIf(e->e.getValue().minute()<minute-1);
        Window old=windows.get(address);
        int count=old==null || old.minute()!=minute?0:old.count();
        if((old==null && windows.size()>=10000) || count>=20) throw new MetricsException(429,ApiErrorCode.METRICS_RATE_LIMITED,60-now.getEpochSecond()%60);
        windows.put(address,new Window(minute,count+1));
    }
}
