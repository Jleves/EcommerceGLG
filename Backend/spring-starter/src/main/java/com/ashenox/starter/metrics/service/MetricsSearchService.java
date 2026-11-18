package com.ashenox.starter.metrics.service;

import com.ashenox.starter.metrics.config.MetricsProperties;
import com.ashenox.starter.metrics.repository.MetricsRepository;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.time.Instant;
import java.util.concurrent.atomic.LongAdder;

@Service
public class MetricsSearchService {
    private static final Logger LOG=LoggerFactory.getLogger(MetricsSearchService.class);
    private final MetricsRepository repository;
    private final MetricsProperties properties;
    private final SearchTermNormalizer normalizer;
    private final LongAdder failures=new LongAdder();
    public MetricsSearchService(MetricsRepository repository,MetricsProperties properties,SearchTermNormalizer normalizer) { this.repository=repository; this.properties=properties; this.normalizer=normalizer; }
    public record SearchActionContext(String id,String occurredAt,String sessionRef,String cookie,String requestFingerprint) { }
    public void recordSearch(SearchActionContext action,String originalTerm,long totalElements,Instant now) {
        if(!properties.isEnabled() || action==null) return;
        try {
            if(action.occurredAt()==null || action.occurredAt().length()>30) return;
            String id=MetricsValues.uuid(action.id()); MetricsValues.uuid(action.sessionRef());
            Instant original=Instant.parse(action.occurredAt()); Instant occurred=MetricsValues.time(original,now);
            var term=normalizer.normalize(originalTerm); if(term.isEmpty()) return;
            repository.write(()->{
                if(!repository.enabled()) return null;
                var session=repository.authorized(action.cookie(),action.sessionRef(),occurred,now);
                String fingerprint=MetricsValues.fingerprint("SEARCH",action.sessionRef(),original,action.requestFingerprint());
                if(repository.duplicate(session.ref(),id,fingerprint)) return null;
                repository.quota(session.ref(),"EVENT",120,now);
                repository.receipt(session,id,"SEARCH",fingerprint,now);
                repository.sql().update("INSERT INTO metric_search_daily VALUES(?,?,1,?) ON DUPLICATE KEY UPDATE search_count=search_count+1,empty_count=empty_count+VALUES(empty_count)",occurred.atZone(MetricsValues.ZONE).toLocalDate(),term.get(),totalElements==0?1:0);
                return null;
            });
        } catch(RuntimeException e) {
            failures.increment();
            // No exception message, query, identity or cookie may enter ordinary logs.
            LOG.debug("event=metrics_search_discarded total={}",failures.sum());
        }
    }
}
