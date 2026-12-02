package com.controlgastos.argon.presentation;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Set;

/**
 * Selective domain-targeted invalidation and refresh coalescing coordinator (Phase 6 — P1).
 * Replaces monolithic refreshAllData() cascades: mutations mark only affected domains dirty,
 * only the currently visible domain refreshes immediately, and hidden domains stay lazy until opened.
 */
public final class DomainInvalidationBus {

    public enum Domain {
        DASHBOARD,
        TRANSACTIONS,
        ACCOUNTS,
        ANALYTICS,
        PLANNING,
        BACKUP,
        SETTINGS,
        PET
    }

    public interface InvalidationListener {
        void onDomainsInvalidated(Set<Domain> invalidatedDomains);
    }

    private final EnumSet<Domain> dirtyDomains = EnumSet.allOf(Domain.class);
    private final EnumMap<Domain, Long> domainVersions = new EnumMap<>(Domain.class);
    private InvalidationListener listener;
    private int batchDepth = 0;
    private final EnumSet<Domain> pendingBatch = EnumSet.noneOf(Domain.class);

    public DomainInvalidationBus() {
        for (Domain d : Domain.values()) {
            domainVersions.put(d, 1L);
        }
    }

    public synchronized void setListener(InvalidationListener listener) {
        this.listener = listener;
    }

    /**
     * Begins a coalesced mutation batch. All invalidate() calls inside the batch are combined
     * into a single notification when endBatch() closes the outermost batch.
     */
    public synchronized void beginBatch() {
        batchDepth++;
    }

    public void endBatch() {
        Set<Domain> toDispatch = null;
        InvalidationListener activeListener;
        synchronized (this) {
            if (batchDepth > 0) {
                batchDepth--;
            }
            activeListener = this.listener;
            if (batchDepth == 0 && !pendingBatch.isEmpty()) {
                toDispatch = Collections.unmodifiableSet(EnumSet.copyOf(pendingBatch));
                pendingBatch.clear();
            }
        }
        if (toDispatch != null && activeListener != null) {
            activeListener.onDomainsInvalidated(toDispatch);
        }
    }

    public void invalidate(Domain... domains) {
        if (domains == null || domains.length == 0) return;
        Set<Domain> toDispatch = null;
        InvalidationListener activeListener;
        synchronized (this) {
            EnumSet<Domain> set = EnumSet.noneOf(Domain.class);
            for (Domain d : domains) {
                if (d == null) continue;
                dirtyDomains.add(d);
                Long current = domainVersions.get(d);
                domainVersions.put(d, (current != null ? current : 0L) + 1L);
                set.add(d);
            }
            if (set.isEmpty()) return;
            if (batchDepth > 0) {
                pendingBatch.addAll(set);
                return;
            }
            activeListener = this.listener;
            toDispatch = Collections.unmodifiableSet(set);
        }
        if (activeListener != null && toDispatch != null) {
            activeListener.onDomainsInvalidated(toDispatch);
        }
    }

    public void invalidateAll() {
        invalidate(Domain.values());
    }

    /**
     * Convenience preset for mutations that change ledger balances / transactions
     * (insert/edit/delete transaction, transfer, notification capture).
     */
    public void invalidateLedgerChange() {
        invalidate(
                Domain.DASHBOARD,
                Domain.TRANSACTIONS,
                Domain.ACCOUNTS,
                Domain.ANALYTICS,
                Domain.PLANNING,
                Domain.BACKUP,
                Domain.PET
        );
    }

    /**
     * Convenience preset for budget, savings goal, recurring rule, or reminder mutations.
     */
    public void invalidatePlanningChange() {
        invalidate(
                Domain.DASHBOARD,
                Domain.PLANNING,
                Domain.BACKUP,
                Domain.PET
        );
    }

    public synchronized boolean isDirty(Domain domain) {
        return domain != null && dirtyDomains.contains(domain);
    }

    /**
     * Atomically checks whether a domain is dirty and clears its dirty flag if so.
     */
    public synchronized boolean consumeDirty(Domain domain) {
        if (domain == null) return false;
        return dirtyDomains.remove(domain);
    }

    public synchronized void markClean(Domain domain) {
        if (domain != null) {
            dirtyDomains.remove(domain);
        }
    }

    public synchronized long getVersion(Domain domain) {
        if (domain == null) return 0L;
        Long v = domainVersions.get(domain);
        return v != null ? v : 0L;
    }

    public synchronized Set<Domain> snapshotDirtyDomains() {
        return dirtyDomains.isEmpty()
                ? Collections.<Domain>emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(dirtyDomains));
    }
}
