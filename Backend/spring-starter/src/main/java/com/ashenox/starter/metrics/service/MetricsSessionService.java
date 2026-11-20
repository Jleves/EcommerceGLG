package com.ashenox.starter.metrics.service;

import com.ashenox.starter.metrics.config.MetricsProperties;
import com.ashenox.starter.metrics.dto.SessionResolution;
import com.ashenox.starter.metrics.repository.MetricsRepository;
import com.ashenox.starter.metrics.repository.MetricsRepository.Session;
import com.ashenox.starter.shared.error.ApiErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import static com.ashenox.starter.metrics.repository.MetricsRepository.utc;

@Service
public class MetricsSessionService {
    private final MetricsRepository repository;
    private final MetricsProperties properties;
    private final MetricsBootstrapLimiter limiter;
    private final SecureRandom random = new SecureRandom();
    public MetricsSessionService(MetricsRepository repository, MetricsProperties properties, MetricsBootstrapLimiter limiter) { this.repository=repository; this.properties=properties; this.limiter=limiter; }
    public record Resolved(SessionResolution body,String cookie) { }
    private record Bootstrap(String ref, byte[] encrypted, byte[] nonce, Instant expires) { }
    private static class BootstrapKeyChangedException extends RuntimeException { }
    private SessionResolution body(Session s,Instant now) { return new SessionResolution(s.ref(),s.state(),now,s.last(),s.last().plusSeconds(1800)); }
    private byte[] crypt(int mode,byte[] value,byte[] nonce) {
        try {
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode,new SecretKeySpec(Base64.getDecoder().decode(properties.getBootstrapKey()),"AES"),new GCMParameterSpec(128,nonce));
            return cipher.doFinal(value);
        } catch (javax.crypto.AEADBadTagException e) { throw new BootstrapKeyChangedException(); }
        catch (java.security.GeneralSecurityException e) { throw new MetricsException(503,ApiErrorCode.METRICS_UNAVAILABLE); }
    }
    public Resolved resolve(String cookie,String bootstrapId,Instant activityAt,Instant now) {
        return resolve(cookie,bootstrapId,activityAt,now,"local");
    }
    public Resolved resolve(String cookie,String bootstrapId,Instant activityAt,Instant now,String address) {
        if (!properties.isEnabled()) return new Resolved(SessionResolution.disabled(now),null);
        if (!repository.enabled()) return new Resolved(SessionResolution.disabled(now),null);
        Session known=cookie==null?null:repository.byHash(MetricsValues.hash(cookie));
        if(known==null || !known.state().equals("ACTIVE") || activityAt==null || !activityAt.isBefore(known.last().plusSeconds(1800))) limiter.acquire(address,now);
        // A concurrent bootstrap can race on its unique key; retry the entire rolled-back transaction once.
        try { return repository.write(()->resolveInside(cookie,bootstrapId,activityAt,now)); }
        catch (DuplicateKeyException e) { return repository.write(()->resolveInside(cookie,bootstrapId,activityAt,now)); }
    }
    private Resolved resolveInside(String cookie,String bootstrapId,Instant activityAt,Instant now) {
        if (!repository.enabled()) return new Resolved(SessionResolution.disabled(now),null);
        String id=MetricsValues.uuid(bootstrapId);
        Instant activity=MetricsValues.time(activityAt,now);
        Session existing=cookie==null?null:repository.byHash(MetricsValues.hash(cookie));
        if (existing!=null) {
            existing=repository.byRef(existing.ref(),true);
            if (existing != null && existing.state().equals("ACTIVE") && activity.isBefore(existing.last().plusSeconds(1800))) {
                if (activity.isBefore(existing.started())) throw MetricsException.invalid();
                repository.quota(existing.ref(),"ACTIVITY",8,now); repository.advance(existing,activity);
                return new Resolved(body(repository.byRef(existing.ref(),false),now),cookie);
            }
        }
        var candidate = repository.sql().queryForList(
                "SELECT session_ref FROM metric_bootstrap WHERE bootstrap_id=?", String.class, id);
        if (!candidate.isEmpty()) {
            Session pending = repository.byRef(candidate.getFirst(), true);
            if (pending == null || !"PENDING".equals(pending.state())) throw MetricsException.expired();
            var previous = repository.sql().query("SELECT * FROM metric_bootstrap WHERE bootstrap_id=? FOR UPDATE",
                    (rs, n) -> new Bootstrap(rs.getString("session_ref"), rs.getBytes("encrypted_secret"),
                            rs.getBytes("nonce"), MetricsRepository.instant(rs, "expires_at")), id);
            if (previous.isEmpty()) throw MetricsException.expired();
            Bootstrap bootstrap = previous.getFirst();
            if (!pending.ref().equals(bootstrap.ref())) throw MetricsException.expired();
            if (now.isAfter(bootstrap.expires())) throw MetricsException.expired();
            try {
                byte[] secret=crypt(Cipher.DECRYPT_MODE,bootstrap.encrypted(),bootstrap.nonce());
                return new Resolved(body(pending,now),Base64.getUrlEncoder().withoutPadding().encodeToString(secret));
            } catch (BootstrapKeyChangedException e) {
                // A rotated key invalidates only pending bootstrap state, never a confirmed session.
                repository.sql().update("DELETE FROM metric_bootstrap WHERE bootstrap_id=?",id);
                repository.sql().update("DELETE FROM metric_session WHERE session_ref=? AND state='PENDING'",bootstrap.ref());
            }
        }
        String ref=UUID.randomUUID().toString(); byte[] secret=new byte[32]; byte[] nonce=new byte[12];
        random.nextBytes(secret); random.nextBytes(nonce);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        String predecessor=existing!=null && existing.state().equals("ACTIVE") && now.isBefore(existing.last().plusSeconds(2400))?existing.ref():null;
        repository.sql().update("INSERT INTO metric_session VALUES(?,?, 'PENDING',?,?,?,?)",ref,MetricsValues.hash(token),utc(activity),utc(activity),utc(activity.plusSeconds(2400)),predecessor);
        repository.sql().update("INSERT INTO metric_bootstrap VALUES(?,?,?,?,?)",id,ref,crypt(Cipher.ENCRYPT_MODE,secret,nonce),nonce,utc(now.plusSeconds(300)));
        return new Resolved(body(repository.byRef(ref,false),now),token);
    }
    public SessionResolution confirm(String cookie,String ref,Instant activityAt,Instant now) {
        if (!properties.isEnabled()) return SessionResolution.disabled(now);
        return repository.write(()->{
            if (!repository.enabled()) return SessionResolution.disabled(now);
            MetricsValues.uuid(ref); Instant activity=MetricsValues.time(activityAt,now);
            if (cookie==null) throw new MetricsException(409,ApiErrorCode.METRICS_COOKIE_UNAVAILABLE);
            Session s=repository.byRef(ref,true);
            if(s==null || !s.hash().equals(MetricsValues.hash(cookie))) throw new MetricsException(409,ApiErrorCode.METRICS_COOKIE_UNAVAILABLE);
            if(s.state().equals("ACTIVE")) {
                if(!activity.isBefore(s.last().plusSeconds(1800))) throw MetricsException.expired();
                return body(s,now);
            }
            Integer valid=repository.sql().queryForObject("SELECT COUNT(*) FROM metric_bootstrap WHERE session_ref=? AND expires_at>=?",Integer.class,ref,utc(now));
            if(valid==0 || s.started().isBefore(now.minusSeconds(300))) throw MetricsException.expired();
            repository.sql().update("UPDATE metric_session SET state='ACTIVE' WHERE session_ref=?",ref);
            repository.sql().update("DELETE FROM metric_bootstrap WHERE session_ref=?",ref);
            var start=s.started().atZone(MetricsValues.ZONE);
            repository.sql().update("INSERT INTO metric_session_hourly VALUES(?,?,1) ON DUPLICATE KEY UPDATE session_count=session_count+1",start.toLocalDate(),start.getHour());
            repository.sql().update("UPDATE metric_capture_state SET first_capture_at=CASE WHEN first_capture_at IS NULL OR first_capture_at>? THEN ? ELSE first_capture_at END WHERE id=1",utc(s.started()),utc(s.started()));
            return body(repository.byRef(ref,false),now);
        });
    }
    public void touch(String cookie,String ref,Instant activityAt,Instant now) {
        if(!properties.isEnabled()) return;
        repository.write(()->{
            if(!repository.enabled()) return null;
            Instant activity=MetricsValues.time(activityAt,now);
            Session s=repository.authorized(cookie,ref,activity,now);
            // The predecessor link authorizes queued events only, never new activity on the old session.
            if(!s.hash().equals(MetricsValues.hash(cookie))) throw MetricsException.expired();
            if(activity.isAfter(s.last())) { repository.quota(ref,"ACTIVITY",8,now); repository.advance(s,activity); }
            return null;
        });
    }
}
