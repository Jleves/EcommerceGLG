package com.ashenox.starter.metrics.service;

import com.ashenox.starter.metrics.config.MetricsProperties;
import com.ashenox.starter.metrics.dto.MetricsEventRequest;
import com.ashenox.starter.metrics.repository.MetricsRepository;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.List;

@Service
public class MetricsIngestionService {
    private final MetricsRepository repository;
    private final MetricsProperties properties;
    public MetricsIngestionService(MetricsRepository repository,MetricsProperties properties) { this.repository=repository; this.properties=properties; }
    public void accept(String cookie,MetricsEventRequest event,Instant now) {
        if(!properties.isEnabled()) return;
        repository.write(()->{
            if(!repository.enabled()) return null;
            String id=MetricsValues.uuid(event.eventId());
            Instant occurred=MetricsValues.time(event.occurredAt(),now);
            boolean product="PRODUCT_VIEW".equals(event.type());
            boolean category="CATEGORY_VIEW".equals(event.type());
            if((!product && !category) || (product && (event.productId()==null || event.categoryId()!=null || event.subcategoryId()!=null))
                    || (category && (event.productId()!=null || (event.categoryId()==null && event.subcategoryId()==null)))) throw MetricsException.invalid();
            for(Long value:new Long[]{event.productId(),event.categoryId(),event.subcategoryId()}) if(value!=null && value<=0) throw MetricsException.invalid();
            var session=repository.authorized(cookie,event.sessionRef(),occurred,now);
            String fingerprint=MetricsValues.fingerprint(event.type(),event.sessionRef(),event.occurredAt(),event.productId(),event.categoryId(),event.subcategoryId());
            if(repository.duplicate(session.ref(),id,fingerprint)) return null;
            var nodes=product?List.of(repository.product(event.productId())):repository.category(event.categoryId(),event.subcategoryId());
            repository.quota(session.ref(),"EVENT",120,now);
            repository.receipt(session,id,event.type(),fingerprint,now);
            for(var node:nodes) repository.visit(session,node,occurred);
            return null;
        });
    }
}
