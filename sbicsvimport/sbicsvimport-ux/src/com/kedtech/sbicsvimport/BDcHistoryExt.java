package com.kedtech.sbicsvimport;

import javax.baja.history.*;
import javax.baja.history.db.BHistoryDatabase;
import javax.baja.history.db.HistoryDatabaseConnection;
import javax.baja.history.ext.BActivePeriod;
import javax.baja.history.ext.BBasicActivePeriod;
import javax.baja.naming.BOrd;
import javax.baja.naming.BOrdList;
import javax.baja.naming.SlotPath;
import javax.baja.nre.annotations.*;
import javax.baja.space.BComponentSpace;
import javax.baja.status.BStatus;
import javax.baja.sys.*;
import javax.baja.timezone.BTimeZone;
import javax.baja.util.BFormat;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

@NiagaraType
@NiagaraProperties({
        @NiagaraProperty(
                name = "status",
                type = "BStatus",
                defaultValue = "BStatus.ok",
                flags = Flags.READONLY | Flags.TRANSIENT
        ),
        @NiagaraProperty(
                name = "faultCause",
                type = "String",
                defaultValue = "",
                flags = Flags.READONLY | Flags.TRANSIENT
        ),
        @NiagaraProperty(
                name = "enabled",
                type = "boolean",
                defaultValue = "false",
                flags = Flags.DEFAULT_ON_CLONE
        ),
        @NiagaraProperty(
                name = "activePeriod",
                type = "BActivePeriod",
                defaultValue = "new BBasicActivePeriod()"
        ),
        @NiagaraProperty(
                name = "active",
                type = "boolean",
                defaultValue = "true",
                flags = Flags.READONLY | Flags.TRANSIENT
        ),
        @NiagaraProperty(
                name = "historyName",
                type = "BFormat",
                defaultValue = "BFormat.make(\"%parent.name%\")"
        ),
        @NiagaraProperty(
                name = "historyNameFormat",
                type = "BFormat",
                defaultValue = "BFormat.make(\"%parent.name%\")",
                flags = Flags.HIDDEN | Flags.TRANSIENT
        ),
        @NiagaraProperty(
                name = "historyConfig",
                type = "BHistoryConfig",
                defaultValue = "new BHistoryConfig()"
        ),
        @NiagaraProperty(
                name = "lastRecord",
                type = "BHistoryRecord",
                defaultValue = "new BStringTrendRecord()",
                flags = Flags.READONLY | Flags.TRANSIENT
        ),
        @NiagaraProperty(
                name = "initialRecordWritten",
                type = "boolean",
                defaultValue = "false",
                flags = Flags.HIDDEN | Flags.TRANSIENT
        )
})
@NiagaraActions({
        @NiagaraAction(
                name = "updateHistoryId",
                flags = Flags.SUMMARY
        ),
        @NiagaraAction(
                name = "syncConfig",
                flags = Flags.READONLY
        ),
        @NiagaraAction(
                name = "activate",
                flags = Flags.READONLY
        ),
        @NiagaraAction(
                name = "deactivate",
                flags = Flags.READONLY
        ),
        @NiagaraAction(
                name="delayedAppend",
                flags = Flags.READONLY
        ),
        @NiagaraAction(
                name = "writeInitialRecord",
                flags = Flags.READONLY
        )
})
public abstract class BDcHistoryExt
        extends BComponent
        implements BIHistorySource
{
    // Properties FIRST
    public static final Property status = newProperty(Flags.READONLY | Flags.TRANSIENT, BStatus.ok, null);
    public static final Property faultCause = newProperty(Flags.READONLY | Flags.TRANSIENT, "", null);
    public static final Property enabled = newProperty(Flags.DEFAULT_ON_CLONE, false, null);
    public static final Property activePeriod = newProperty(0, new BBasicActivePeriod(), null);
    public static final Property active = newProperty(Flags.READONLY | Flags.TRANSIENT, true, null);
    public static final Property historyName = newProperty(Flags.SUMMARY, "", null);
    public static final Property historyNameFormat = newProperty(Flags.HIDDEN, BFormat.make("%parent.name%"), null);
    public static final Property historyConfig = newProperty(0, new BHistoryConfig(), null);
    public static final Property lastRecord = newProperty(Flags.READONLY | Flags.TRANSIENT, new BStringTrendRecord(), null);
    public static final Property initialRecordWritten = newProperty(Flags.HIDDEN | Flags.TRANSIENT, false, null);

    // Actions
    public static final Action updateHistoryId = newAction(Flags.SUMMARY, null);
    public static final Action syncConfig = newAction(Flags.READONLY, null);
    public static final Action activate = newAction(Flags.READONLY, null);
    public static final Action deactivate = newAction(Flags.READONLY, null);
    public static final Action delayedAppend = newAction(Flags.READONLY, null);
    public static final Action writeInitialRecord = newAction(Flags.READONLY, null);

    // Type LAST
    public static final Type TYPE = Sys.loadType(BDcHistoryExt.class);
    private static final Logger log = Logger.getLogger("dcrack.history");
    // Add these fields to track scheduled writes
    private long lastScheduledChangeId = 0;
    private final Object scheduleLock = new Object();
    // Add this field with the other instance variables
    protected boolean isWriteScheduled = false;
    // Instance variables
    boolean initHistorySuccessful = false;
    private BAbsTime nextValidThreshold = null;
    protected boolean inInit = false;
    BIHistory history;
    private Clock.Ticket ticket;
    private boolean start = true;
    protected BAbsTime lastWriteTimestamp = null;
    private Clock.Ticket delayedAppendTicket;

    public BDcHistoryExt() {
        super();
    }

    @Override
    public Type getType() { return TYPE; }

    // Getters and Setters
    public BStatus getStatus() { return (BStatus)get(status); }
    public void setStatus(BStatus v) { set(status, v, null); }

    public String getFaultCause() { return getString(faultCause); }
    public void setFaultCause(String v) { setString(faultCause, v, null); }

    public boolean getEnabled() { return getBoolean(enabled); }
    public void setEnabled(boolean v) { setBoolean(enabled, v, null); }

    public BActivePeriod getActivePeriod() { return (BActivePeriod)get(activePeriod); }
    public void setActivePeriod(BActivePeriod v) { set(activePeriod, v, null); }

    public boolean getActive() { return getBoolean(active); }
    public void setActive(boolean v) {
        setBoolean(active, v, null);
    }

    public String getHistoryName() { return getString(historyName); }
    public void setHistoryName(String v) {
        String oldValue = getHistoryName();
        setString(historyName, v, null);

        // When history name changes, update the history ID if we're initialized
        if (!oldValue.equals(v) && initHistorySuccessful && getEnabled()) {
            try {
                // Reschedule history with new name
                initHistory();
                log.info("History name changed to: " + v);
            } catch (Exception e) {
                log.warning("Failed to update history name: " + e.getMessage());
                setFault(e);
            }
        }
    }

    public BFormat getHistoryNameFormat() { return (BFormat)get(historyNameFormat); }
    public void setHistoryNameFormat(BFormat v) { set(historyNameFormat, v, null); }

    public BHistoryConfig getHistoryConfig() { return (BHistoryConfig)get(historyConfig); }
    public void setHistoryConfig(BHistoryConfig v) { set(historyConfig, v, null); }

    public BHistoryRecord getLastRecord() { return (BHistoryRecord)get(lastRecord); }
    public void setLastRecord(BHistoryRecord v) { set(lastRecord, v, null); }

    public boolean getInitialRecordWritten() { return getBoolean(initialRecordWritten); }
    public void setInitialRecordWritten(boolean v) { setBoolean(initialRecordWritten, v, null); }

    // Action methods
    public void updateHistoryId() { invoke(updateHistoryId, null, null); }
    public void syncConfig() { invoke(syncConfig, null, null); }
    public void activate() { invoke(activate, null, null); }
    public void deactivate() { invoke(deactivate, null, null); }
    public void delayedAppend() { invoke(delayedAppend, null, null); }
    public void writeInitialRecord() { invoke(writeInitialRecord, null, null); }

    /**
     * Get the parent DC Rack component
     */
    public BDcRack getParentDcRack() {
        BComponent parent = (BComponent) getParent();
        if (parent instanceof BDcRack) {
            return (BDcRack) parent;
        }
        return null;
    }

    /**
     * Get the source ord for history - implements BIHistorySource interface
     */
    public BOrd getSourceOrd() {
        BComponentSpace cs = getComponentSpace();
        if (cs == null) {
            log.warning("ComponentSpace is null");
            return null;
        }
        BOrd base = cs.getOrdInSession();
        if (base == null) {
            log.warning("Base ord is null");
            return null;
        }

        BOrd slotPath = getSlotPathOrd();
        if (slotPath == null) {
            log.warning("SlotPath is null");
            return null;
        }

        return BOrd.make(base, slotPath);
    }

    /**
     * Get the handle ord - required by BIHistorySource interface
     */
    public BOrd getHandleOrd() {
        try {
            BOrd slotPath = getSlotPathOrd();
            if (slotPath != null) {
                return BOrd.make(slotPath.parse());
            }
        } catch (Exception e) {
            log.warning("Error getting handle ord: " + e.getMessage());
        }
        return BOrd.NULL;
    }

    /**
     * Resolve history name from format (kept for backward compatibility)
     */
    public String resolveHistoryName() {
        String name = getHistoryName();
        if (name != null && !name.trim().isEmpty()) {
            return SlotPath.escape(SlotPath.unescape(name));
        }
        BFormat pattern = getHistoryNameFormat();
        return SlotPath.escape(SlotPath.unescape(pattern.format(this)));
    }

    /**
     * Update history ID based on resolved name
     */
    public void doUpdateHistoryId() {
        String newName = resolveHistoryName();
        BHistoryId id = getHistoryConfig().getId();
        BHistoryId newId = BHistoryId.make(getStationName(), newName);
        if (!id.equals(newId)) {
            try {
                initHistory();
            } catch (Exception e) {
                setFault(e);
            }
        }
    }

    /**
     * Initialize history - Check for duplicate historyId only
     */
    /**
     * Initialize history - Check for duplicate historyId only
     */
    public void initHistory() throws IOException, HistoryException {
        if (!getEnabled()) {
            log.info("History not enabled, skipping init");
            return;
        }
        if (inInit) {
            log.fine("Already initializing history, skipping duplicate call");
            return;
        }

        // Check if parent rack exists
        BDcRack parent = getParentDcRack();
        if (parent == null) {
            String errorMsg = "Cannot initialize history - parent rack not found";
            log.warning(errorMsg);
            initHistorySuccessful = false;
            setStatus(BStatus.makeFault(getStatus(), true));
            setFaultCause("PARENT_RACK_NOT_FOUND: " + errorMsg);
            throw new HistoryException(errorMsg);
        }

        try {
            BHistoryService service = (BHistoryService)Sys.getService(BHistoryService.TYPE);
            if (service == null) {
                throw new HistoryException("History service not available");
            }

            BHistoryDatabase db = service.getDatabase();
            if (db == null) {
                throw new HistoryException("History database not available");
            }

            try (HistoryDatabaseConnection conn = db.getDbConnection(null)) {
                BHistoryConfig config = getHistoryConfig();

                // Use history name from property
                inInit = true;
                BFormat oldFormat = getHistoryNameFormat();
                String oldName = config.getHistoryName();

                if (oldName != null && oldName.length() != 0) {
                    config.setHistoryName("");
                    setHistoryNameFormat(BFormat.DEFAULT);
                    String oldResolved = oldFormat.format(this);
                    if (!oldName.equals(oldResolved)) {
                        setHistoryName(oldName);
                    }
                }
                inInit = false;


                String hallNo = parent.getServerHall();
                if (hallNo != null) {
                    // Step 1: remove $ encoding like $3, $20
                    hallNo = hallNo.replaceAll("\\$\\d+", "");

                    // Step 2: replace remaining special characters with _
                    hallNo = hallNo.replaceAll("[^a-zA-Z0-9_]", "_");
                }
                String historyDisplayName = parent.getRow() + "_" + parent.getRackNo() + "_History";
                setHistoryName(historyDisplayName);
                // Resolve history name from the historyName property
//                String historyDisplayName = resolveHistoryName();

                // If history name is empty, generate from rack
//                if (historyDisplayName == null || historyDisplayName.trim().isEmpty()) {
//                    String hallNo = parent.getServerHall();
//                    if (hallNo != null) {
//                        // Step 1: remove $ encoding like $3, $20
//                        hallNo = hallNo.replaceAll("\\$\\d+", "");
//
//                        // Step 2: replace remaining special characters with _
//                        hallNo = hallNo.replaceAll("[^a-zA-Z0-9_]", "_");
//                    }
//                    historyDisplayName = parent.getRow() + "_" + parent.getRackNo() + "_History";
//                    setHistoryName(historyDisplayName);
//                }

                // Resolve history ID name (use the same as display name)
                String historyIdName = historyDisplayName;

                // Create history ID from station name and resolved history ID name
                BHistoryId historyId = BHistoryId.make(getStationName(), historyIdName);

                // CRITICAL FIX: Check if history ID already exists AND if we're changing to a new ID
                boolean historyIdExists = conn.exists(historyId);
                BHistoryId currentId = config.getId();
                boolean isChangingId = (currentId != null && !currentId.isNull() &&
                        !currentId.equals(historyId));

                // If we're changing to a different ID that already exists, we need to handle it
                if (isChangingId && historyIdExists) {
                    // Check if this history ID belongs to this rack's previous configuration
                    // If it's a new ID we want to use, we need to create it
                    log.info("Switching to existing history ID: " + historyIdName);
                    history = conn.getHistory(historyId);
                    if (history == null) {
                        log.warning("History ID exists but cannot retrieve history");
                    }
                } else if (!historyIdExists) {
                    // Create new history if it doesn't exist
                    log.info("Creating new history with ID: " + historyIdName + ", Name: " + historyDisplayName);

                    // Set source and handle
                    BOrd sourceOrd = getSourceOrd();
                    if (sourceOrd != null) {
                        BOrdList sourceList = BOrdList.make(sourceOrd);
                        config.setSource(sourceList);
                    }

                    BOrd handleOrd = getHandleOrd();
                    if (handleOrd != null) {
                        config.setSourceHandle(handleOrd);
                    }

                    config.setId(historyId);
                    config.setHistoryName(historyDisplayName);
                    config.setTimeZone(BTimeZone.getLocal());

                    Type recordType = getRecordType();
                    if (recordType != null) {
                        config.setRecordType(recordType.getTypeSpec());
                    } else {
                        throw new HistoryException("Record type is null");
                    }

                    BTimeZone configuredTimezone = BTimeZone.getLocal();
                    if (this instanceof BDcRackValueChangedExt) {
                        configuredTimezone = ((BDcRackValueChangedExt)this).getTimezone();
                    }

                    // Set timezone in config
                    config.setTimeZone(configuredTimezone);
                    conn.createHistory(config);
                    log.info("✅ History created: " + historyIdName);
                    history = conn.getHistory(historyId);
                } else {
                    // History ID exists and we're not changing ID, just get it
                    log.info("Using existing history: " + historyIdName);
                    history = conn.getHistory(historyId);
                }

                if (history == null) {
                    throw new HistoryException("Failed to get or create history instance");
                }

                // Update the component's history config
                config.setId(historyId);
                config.setHistoryName(historyDisplayName);

                initHistorySuccessful = true;
                setStatus(BStatus.ok);
                setFaultCause("");
                updateStatus();

                // Reset initial record written flag when changing history ID
                if (isChangingId) {
                    log.info("History ID changed from '" + currentId + "' to '" + historyId + "'");
                    setInitialRecordWritten(false);
                    // Write initial record for new history
                    writeInitialRecord();
                } else if (!getInitialRecordWritten()) {
                    // Write initial record for new history
                    log.info("New history extension detected - writing initial record with current values");
                    writeInitialRecord();
                }
            }
            if (!getInitialRecordWritten()) {
                log.info("New history extension detected - writing initial record with current values");
                writeInitialRecord();
            }

        } catch (HistoryException e) {
            initHistorySuccessful = false;
            String errorMsg = e.getMessage();
            log.severe(errorMsg);

            if (!getStatus().isFault()) {
                setFault(e);
            }
            throw e;

        } catch (Exception e) {
            initHistorySuccessful = false;
            String errorMsg = "Failed to initialize history: " + e.getMessage();
            log.severe(errorMsg);

            if (getStatus().isFault()) {
                throw new HistoryException(errorMsg, e);
            } else {
                setFault(e);
            }
        }
    }
    /**
     * Resolve history ID name (from historyConfig ID or generate)
     */
    private String resolveHistoryIdName() {
        String name = getHistoryName();
        if (name != null && !name.trim().isEmpty()) {
            return name;
        }

        BHistoryId currentId = getHistoryConfig().getId();
        if (currentId != null && !currentId.isNull()) {
            return currentId.getHistoryName();
        }

        // Generate from parent or use default
        BDcRack parent = getParentDcRack();
        if (parent != null) {
            return parent.getDcName() + "_" + parent.getRackNo() + "_History";
        }
        return "RackHistory_" + System.currentTimeMillis();
    }

    /**
     * Write initial record with current component values
     */
    public void doWriteInitialRecord() {
        try {
            if (!getEnabled()) {
                log.info("History not enabled, skipping initial record");
                return;
            }

            if (!initHistorySuccessful) {
                log.warning("History not initialized, cannot write initial record");
                return;
            }

            BDcRack parent = getParentDcRack();
            if (parent == null) {
                log.warning("Parent DC Rack not found, cannot write initial record");
                return;
            }

            log.info("Writing initial history record for rack: " + parent.getRackNo());

            start = true;

            BAbsTime now = BAbsTime.now();
            writeRecord(now);

            setInitialRecordWritten(true);

            log.info("✅ Initial history record written successfully for rack: " + parent.getRackNo());

        } catch (Exception e) {
            log.log(Level.SEVERE, "Failed to write initial history record", e);
            setFault(e);
        }
    }

    /**
     * Helper method to set fault without exception
     */
    private void setFault(boolean fault, String cause) {
        setStatus(BStatus.makeFault(getStatus(), fault));
        setFaultCause(cause);
    }

    /**
     * Check if this is the first record (START flag should be set)
     */
    protected boolean isStart() {
        return start;
    }

    /**
     * Set the start flag for the next record
     */
    protected void setStart(boolean start) {
        this.start = start;
    }

    /**
     * Enhanced setFault method to handle specific error types
     */
    protected void setFault(Throwable ex) {
        log.log(Level.SEVERE, "History extension fault", ex);
        setStatus(BStatus.makeFault(getStatus(), true));

        String message = ex.getMessage();
        if (message == null || message.isEmpty()) {
            message = ex.getClass().getSimpleName();
        }

        // Add specific prefixes for duplicate checks
        if (message.contains("DUPLICATE HISTORY ID")) {
            message = "HISTORY_ID_DUPLICATE: " + message;
        } else if (message.contains("PARENT_RACK_NOT_FOUND")) {
            message = "PARENT_RACK_ERROR: " + message;
        }

        setFaultCause(message);
    }

    /**
     * Append a record to history
     */
    public void append(BTrendRecord record) throws IOException, HistoryException {
        if (!getEnabled() || !isRunning() || !Sys.atSteadyState()) {
            log.fine("Cannot append: enabled=" + getEnabled() +
                    ", running=" + isRunning() +
                    ", steadyState=" + Sys.atSteadyState());
            return;
        }

        if (start) {
            record.setTrendFlags(record.getTrendFlags().set(BTrendFlags.START, true));
        }

        int retryCount = 0;
        while (retryCount < 2) {
            try {
                BHistoryService service = (BHistoryService)Sys.getService(BHistoryService.TYPE);
                if (service == null) {
                    throw new HistoryException("History service not available");
                }

                BHistoryDatabase db = service.getDatabase();

                try (HistoryDatabaseConnection conn = db.getDbConnection(null)) {
                    synchronized(this) {
                        if (history == null) {
                            initHistory();
                        }

                        if (history != null) {
                            conn.append(history, record);
                            start = false;
                            setLastRecord((BHistoryRecord)record.newCopy());

                            if (!getInitialRecordWritten()) {
                                setInitialRecordWritten(true);
                            }

                            log.fine("✅ Record appended to history: " + getHistoryConfig().getId().getHistoryName());
                        }
                    }

                    if (history != null) {
                        updateStatus();
                    }
                    break;
                }
            } catch (HistoryNotFoundException ex) {
                if (retryCount != 0) {
                    boolean wasFault = getStatus().isFault();
                    setFault(ex);
                    if (!wasFault) {
                        throw ex;
                    }
                    break;
                }
                initHistory();
                retryCount++;
            } catch (Exception ex) {
                boolean wasFault = getStatus().isFault();
                setFault(ex);
                if (wasFault) {
                    break;
                }
                if (ex instanceof HistoryException)
                    throw (HistoryException) ex;
                else
                    throw new HistoryException(ex);
            }
        }
    }

    /**
     * Sync configuration with database
     */
    public void doSyncConfig() {
        if (initHistorySuccessful) {
            try {
                BHistoryService service = (BHistoryService)Sys.getService(BHistoryService.TYPE);
                BHistoryDatabase db = service.getDatabase();
                try (HistoryDatabaseConnection conn = db.getDbConnection(null)) {
                    conn.reconfigureHistory(getHistoryConfig());
                    log.info("Configuration synced for history: " + getHistoryConfig().getId().getHistoryName());
                }
            } catch (Exception e) {
                setFault(e);
            }
        }
    }

    /**
     * Get record type (to be implemented by subclasses)
     */
    public abstract Type getRecordType();

    /**
     * Write a record (to be implemented by subclasses)
     */
    public abstract void writeRecord(BAbsTime timestamp) throws IOException;

    /**
     * Update status based on current state
     */
    protected void updateStatus() {
        if (!getEnabled()) {
            setStatus(BStatus.disabled);
            setFaultCause("");
            log.fine("Status: Disabled");
        } else {
            BHistoryId historyId = getHistoryConfig().getId();
            boolean validName = (historyId != null && historyId.isValid());

            if (!validName) {
                setStatus(BStatus.fault);
                String idStr = historyId == null ? "null" : historyId.toString();
                setFaultCause("Invalid history name: " + idStr);
                log.warning("Invalid history name: " + idStr);
            } else if (initHistorySuccessful && history != null) {
                setStatus(BStatus.ok);
                setFaultCause("");
                log.fine("Status: OK - History: " + historyId.getHistoryName());
            } else {
                setStatus(BStatus.makeDisabled(getStatus(), false));
                setFaultCause("History not initialized");
                log.fine("Status: Not initialized");
            }
        }
    }

    /**
     * Handle property changes with debouncing
     */
    @Override
    public void changed(Property prop, Context cx) {
        super.changed(prop, cx);

        if (cx != Context.decoding && isRunning()) {
            try {
                Sys.getService(BHistoryService.TYPE);
            } catch (Exception e) {
                return;
            }

            if (prop.equals(enabled)) {
                log.info("Enabled property changed to: " + getEnabled());
                if (getEnabled()) {
                    // ADD THIS CHECK - don't init if already initializing
                    if (!initHistorySuccessful) {
                        try {
                            initHistory();
                        } catch (Exception e) {
                            setFault(e);
                        }
                    }
                } else {
                    if (ticket != null) {
                        ticket.cancel();
                        ticket = null;
                    }
                    history = null;
                    updateStatus();
                }
            } else if (prop.equals(historyName)) {
                if (inInit) {
                    return;
                }
                log.info("History name changed to: " + getHistoryName());

                // ADD THIS CHECK - only reinit if actually different and successful
                BHistoryConfig config = getHistoryConfig();
                String currentHistoryName = config != null ? config.getHistoryName() : null;
                String newHistoryName = getHistoryName();

                if (currentHistoryName != null && !currentHistoryName.equals(newHistoryName)) {
                    try {
                        // Reset flag to allow reinit
                        initHistorySuccessful = false;
                        initHistory();
                    } catch (Exception e) {
                        setFault(e);
                    }
                }
            } else if (prop.equals(activePeriod)) {
                try {
                    scheduleActivation();
                } catch (Exception e) {
                    setFault(e);
                }
            } else if (!prop.equals(status) && !prop.equals(faultCause) && !prop.equals(initialRecordWritten)) {
                // REMOVED: Don't schedule writes here
            }
        }
    }
//    @Override
//    public void changed(Property prop, Context cx) {
//        super.changed(prop, cx);
//
//        if (cx != Context.decoding && isRunning()) {
//            try {
//                Sys.getService(BHistoryService.TYPE);
//            } catch (Exception e) {
//                return;
//            }
//
//            if (prop.equals(enabled)) {
//                log.info("Enabled property changed to: " + getEnabled());
//                if (getEnabled()) {
//                    try {
//                        initHistory();
//                    } catch (Exception e) {
//                        setFault(e);
//                    }
//                } else {
//                    if (ticket != null) {
//                        ticket.cancel();
//                        ticket = null;
//                    }
//                    history = null;
//                    updateStatus();
//                }
//            } else if (prop.equals(historyName)) {
//                if (inInit) {
//                    return;
//                }
//                log.info("History name changed to: " + getHistoryName());
//                try {
//                    initHistory();
//                } catch (Exception e) {
//                    setFault(e);
//                }
//            } else if (prop.equals(activePeriod)) {
//                try {
//                    scheduleActivation();
//                } catch (Exception e) {
//                    setFault(e);
//                }
//            } else if (!prop.equals(status) && !prop.equals(faultCause) && !prop.equals(initialRecordWritten)) {
//                // REMOVED: Don't schedule writes here - let BDcRackValueChangedExt handle it
//            }
//        }
//    }

    void scheduleDelayedAppend() {
        // If a write is already scheduled, don't schedule another one
        if (isWriteScheduled) {
            return;
        }

        // Cancel any existing ticket
        if (delayedAppendTicket != null) {
            delayedAppendTicket.cancel();
            delayedAppendTicket = null;
        }

        BAbsTime now = BAbsTime.now();
        BAbsTime triggerTime = now.add(BRelTime.make(1000)); // 1 second delay

        isWriteScheduled = true;
        delayedAppendTicket = Clock.schedule(this, triggerTime, delayedAppend, null);
    }

    // Action method
    public void doDelayedAppend() {
        delayedAppendTicket = null;
        isWriteScheduled = false; // Reset the flag

        try {
            if (getEnabled() && history != null && initHistorySuccessful) {
                BAbsTime now = BAbsTime.now();
                if (lastWriteTimestamp != null) {
                    long timeSinceLastWrite = now.getMillis() - lastWriteTimestamp.getMillis();
                    if (timeSinceLastWrite < 900) { // 900ms minimum
                        return;
                    }
                }

                writeRecord(now);
            } else {
                // Not in valid state
            }
        } catch (Exception e) {
            setFault(e);
        }
    }

    /**
     * Schedule activation based on active period
     */
    private void scheduleActivation() throws IOException {
        if (ticket != null) {
            ticket.cancel();
            ticket = null;
        }

        BActivePeriod activePeriod = getActivePeriod();
        if (!activePeriod.isNeverActive()) {
            BAbsTime now = BAbsTime.now();
            if (activePeriod.isActive(now)) {
                doActivate();
            } else {
                BAbsTime next = activePeriod.getNextActive(now);
                if (next != null) {
                    ticket = Clock.schedule(this, next, activate, null);
                }
            }
        }
    }

    /**
     * Activate history recording
     */
    public void doActivate() {
        start = true;
        try {
            BAbsTime now = BAbsTime.now();
            log.info("History recording activated");

            if (!getInitialRecordWritten()) {
                log.info("Activation triggered - writing initial record");
                writeInitialRecord();
            }

            scheduleDeactivation();
        } catch (Exception e) {
            setFault(e);
        }
    }

    /**
     * Schedule deactivation
     */
    private void scheduleDeactivation() throws IOException {
        if (ticket != null) {
            ticket.cancel();
            ticket = null;
        }

        BActivePeriod activePeriod = getActivePeriod();
        if (!activePeriod.isNeverActive()) {
            BAbsTime now = BAbsTime.now();
            if (activePeriod.isActive(now)) {
                BAbsTime next = activePeriod.getNextInactive(now);
                if (next != null) {
                    ticket = Clock.schedule(this, next, deactivate, null);
                }
            } else {
                doDeactivate();
            }
        }
    }

    /**
     * Deactivate history recording
     */
    public void doDeactivate() {
        try {
            log.info("History recording deactivated");
            scheduleActivation();
        } catch (Exception e) {
            setFault(e);
        }
    }

    /**
     * Lifecycle methods
     */
    @Override
    public void started() throws Exception {
        super.started();
        log.info("History extension started");

        setFlags(lastRecord, getFlags(lastRecord) | Flags.TRANSIENT);

        Type recType = getRecordType();
        if (!recType.is(BTrendRecord.TYPE)) {
            throw new HistoryException("Record type must be a trend record. (actual type = " + recType.getTypeSpec() + ")");
        }

        BHistoryConfig config = getHistoryConfig();
        if (!config.getRecordType().equals(recType.getTypeSpec())) {
            config.setRecordType(recType.getTypeSpec());
        }

        if (getEnabled()) {
            new Thread(() -> {
                try {
                    Thread.sleep(1000); // Increased to 1 second to ensure parent is attached
                    initHistory();
                    log.info("History initialization completed in background");
                } catch (Exception e) {
                    log.warning("Background history init failed: " + e.getMessage());
                    setFault(e);
                }
            }, "HistoryInit-" + System.currentTimeMillis()).start();
        } else {
            updateStatus();
        }
    }

    @Override
    public void stopped() throws Exception {
        super.stopped();
        history = null;
        if (ticket != null) {
            ticket.cancel();
            ticket = null;
        }
    }

    /**
     * Get history instance
     */
    public BIHistory getHistory() {
        return history;
    }

    /**
     * Handle history config changes - implements BIHistorySource
     */
    public void historyConfigChanged(BHistoryConfig config, Property p) {
        if (!isRunning()) return;
        if (config != getHistoryConfig()) return;

        log.info("History config changed: " + p.getName());
        updateStatus();

        doSyncConfig();
    }

    /**
     * Add helper method to get station name
     */
    private String getStationName() {
        try {
            return Sys.getStation().getStationName();
        } catch (Exception e) {
            return "local";
        }
    }
}

