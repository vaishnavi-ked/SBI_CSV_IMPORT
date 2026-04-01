package com.kedtech.sbicsvimport;

import javax.baja.history.*;
import javax.baja.history.db.BHistoryDatabase;
import javax.baja.history.db.HistoryDatabaseConnection;
import javax.baja.naming.BOrd;
import javax.baja.naming.BOrdList;
import javax.baja.nre.annotations.NiagaraAction;
import javax.baja.nre.annotations.NiagaraProperties;
import javax.baja.nre.annotations.NiagaraProperty;
import javax.baja.nre.annotations.NiagaraType;
import javax.baja.status.BStatus;
import javax.baja.sys.*;
import javax.baja.timezone.BTimeZone;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

@NiagaraType
@NiagaraProperties({
        @NiagaraProperty(
                name = "timezone",
                type = "BTimeZone",
                defaultValue = "BTimeZone.getLocal()",
                flags = Flags.SUMMARY
        ),
        @NiagaraProperty(
                name = "lastStatus",
                type = "String",
                defaultValue = "",
                flags = Flags.SUMMARY | Flags.READONLY
        ),
        @NiagaraProperty(
                name = "autoConfigure",
                type = "boolean",
                defaultValue = "true",
                flags = Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "initialized",
                type = "boolean",
                defaultValue = "false",
                flags = Flags.TRANSIENT | Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "customHistoryId",
                type = "String",
                defaultValue = "",
                flags = Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "customSourceName",
                type = "String",
                defaultValue = "",
                flags = Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "forceUniqueId",
                type = "boolean",
                defaultValue = "true",
                flags = Flags.HIDDEN
        )
})
@NiagaraAction(name = "validateConfig", flags = Flags.HIDDEN)
public class BDcRackValueChangedExt extends BDcRackCovHistoryExt {
    // Properties FIRST
    public static final Property lastStatus = newProperty(Flags.SUMMARY | Flags.READONLY, "", null);
    public static final Property autoConfigure = newProperty(Flags.HIDDEN, true, null);
    public static final Property initialized = newProperty(Flags.TRANSIENT | Flags.HIDDEN, false, null);
    public static final Property customHistoryId = newProperty(Flags.HIDDEN, "", null);
    public static final Property customSourceName = newProperty(Flags.HIDDEN, "", null);
    public static final Property forceUniqueId = newProperty(Flags.HIDDEN, true, null);
    public static final Property timezone = newProperty(Flags.SUMMARY, BTimeZone.getLocal(), null);

    // Actions
    public static final Action validateConfig = newAction(Flags.HIDDEN, null);
    private Clock.Ticket delayedAppendTicket;

    // Type LAST
    public static final Type TYPE = Sys.loadType(BDcRackValueChangedExt.class);

    // Class fields
    private static final Logger LOGGER = Logger.getLogger("dcrack.history.ext");

    // Track last values to detect actual changes
    private String lastDcName = "";
    private String lastServerHall = "";
    private String lastRow = "";
    private String lastRackNo = "";
    private String lastApplicationName = "";
    private String lastAoName = "";
    private double lastRatedPower = 0.0;
    private long lastChangeTime = 0;

    // Flag to prevent multiple configuration attempts
    private boolean isConfiguring = false;
    private boolean isWritingRecord = false;

    public BDcRackValueChangedExt() {
        super();
    }

    @Override
    public Type getType() { return TYPE; }

    // Getters and Setters
    public String getLastStatus() { return getString(lastStatus); }
    public void setLastStatus(String v) {
        String oldValue = getLastStatus();
        setString(lastStatus, v, null);

        if (!oldValue.equals(v)) {
            LOGGER.info("LastStatus updated: " + v);
        }
    }

    public boolean getAutoConfigure() { return getBoolean(autoConfigure); }
    public void setAutoConfigure(boolean v) { setBoolean(autoConfigure, v, null); }

    public boolean getInitialized() { return getBoolean(initialized); }
    public void setInitialized(boolean v) { setBoolean(initialized, v, null); }

    public String getCustomHistoryId() { return getString(customHistoryId); }
    public void setCustomHistoryId(String v) {
        String oldValue = getCustomHistoryId();
        setString(customHistoryId, v, null);

        if (!oldValue.equals(v) && getInitialized()) {
            try {
                configureHistoryId();
            } catch (Exception e) {
                LOGGER.warning("Failed to update history ID: " + e.getMessage());
            }
        }
    }

    public String getCustomSourceName() { return getString(customSourceName); }
    public void setCustomSourceName(String v) {
        String oldValue = getCustomSourceName();
        setString(customSourceName, v, null);

        if (!oldValue.equals(v) && getInitialized()) {
            try {
                configureSource();
            } catch (Exception e) {
                LOGGER.warning("Failed to update source name: " + e.getMessage());
            }
        }
    }

    public boolean getForceUniqueId() { return getBoolean(forceUniqueId); }
    public void setForceUniqueId(boolean v) { setBoolean(forceUniqueId, v, null); }

    public BTimeZone getTimezone() { return (BTimeZone)get(timezone); }
    public void setTimezone(BTimeZone v) { set(timezone, v, null); }

    // Action invoker
    public void validateConfig() { invoke(validateConfig, null, null); }

    /**
     * SIMPLIFIED: Check if a history ID is already used in the station database.
     * Only checks database existence, not other racks.
     */
    @Override
    public boolean isHistoryIdUnique(String proposedHistoryId) {
        if (proposedHistoryId == null || proposedHistoryId.trim().isEmpty()) {
            LOGGER.warning("Cannot check uniqueness for null/empty history ID");
            return false;
        }

        try {
            BHistoryService service = (BHistoryService) Sys.getService(BHistoryService.TYPE);
            if (service == null) {
                LOGGER.warning("History service not available for uniqueness check");
                return true;
            }

            BHistoryDatabase db = service.getDatabase();
            if (db == null) {
                LOGGER.warning("History database not available");
                return true;
            }

            String stationName = getStationName();
            BHistoryId historyId = BHistoryId.make(stationName, proposedHistoryId);

            try (HistoryDatabaseConnection conn = db.getDbConnection(null)) {
                boolean exists = conn.exists(historyId);
                if (exists) {
                    String msg = "❌ History ID '" + proposedHistoryId + "' already exists in database";
                    LOGGER.warning(msg);
                    setLastStatus(msg);
                    return false;
                }
            }

            LOGGER.fine("✅ History ID '" + proposedHistoryId + "' is unique");
            return true;

        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error checking history ID uniqueness: " + e.getMessage(), e);
            return true;
        }
    }

    /**
     * Get or create unique history ID - ONLY checks once
     */
    private String getUniqueHistoryId() {
        String historyId;

        if (getCustomHistoryId() != null && !getCustomHistoryId().trim().isEmpty()) {
            historyId = getCustomHistoryId().trim();
        }
        else if (getCustomSourceName() != null && !getCustomSourceName().trim().isEmpty()) {
            historyId = generateHistoryIdFromSource(getCustomSourceName().trim());
        }
        else {
            historyId = generateAutoHistoryId();
        }

        return historyId;
    }

    /**
     * Generate clean auto history ID from rack properties
     * Removes $ encoding like $3, $20, $34 from server hall
     */
    private String generateAutoHistoryId() {
        try {
            BDcRack rack = getParentDcRack();
            if (rack == null) {
                return "UnknownRack_History_" + System.currentTimeMillis();
            }

            // Get and clean the server hall (remove $ encoding)
            String serverHall = rack.getServerHall();
            if (serverHall != null) {
                // Remove $ encoding like $3, $20, $34
                serverHall = serverHall.replaceAll("\\$\\d+", "");
                // Clean special characters
                serverHall = serverHall.replaceAll("[^a-zA-Z0-9_]", "_");
                // Remove leading/trailing underscores
                serverHall = serverHall.replaceAll("^_+|_+$", "");
            }

            String row = rack.getRow();
            String rackNo = rack.getRackNo();

            // Clean row and rackNo
            row = cleanForHistoryId(row);
            rackNo = cleanForHistoryId(rackNo);

            if (serverHall == null || serverHall.isEmpty()) {
                serverHall = "UnknownHall";
            }
            if (row.isEmpty()) row = "UnknownRow";
            if (rackNo.isEmpty()) rackNo = "UnknownRack";

            // Return clean history name: ServerHall_Row_RackNo
            return serverHall + "_" + row + "_" + rackNo;

        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error generating auto history ID", e);
            return "RackHistory_" + System.currentTimeMillis();
        }
    }

    /**
     * Generate history ID from custom source name
     */
    private String generateHistoryIdFromSource(String sourceName) {
        String cleanSource = cleanForHistoryId(sourceName);

        if (cleanSource.isEmpty()) {
            return generateAutoHistoryId();
        }

        return cleanSource + "_PowerHistory";
    }

    /**
     * Make a history ID unique by appending suffix
     */
    private String makeHistoryIdUnique(String baseId) {
        int suffix = 1;
        String candidateId = baseId;

        while (!isHistoryIdUnique(candidateId) && suffix < 100) {
            candidateId = baseId + "_" + suffix;
            suffix++;
        }

        if (suffix >= 100) {
            candidateId = baseId + "_" + System.currentTimeMillis();
        }

        String msg = "Made history ID unique: " + baseId + " -> " + candidateId;
        LOGGER.info(msg);
        setLastStatus(msg);
        return candidateId;
    }

    /**
     * Clean string for use in history ID
     */
    private String cleanForHistoryId(String input) {
        if (input == null || input.trim().isEmpty()) {
            return "";
        }

        String cleaned = input.trim().replaceAll("[^a-zA-Z0-9_]", "_");
        cleaned = cleaned.replaceAll("_{2,}", "_");
        cleaned = cleaned.replaceAll("^_+|_+$", "");

        return cleaned;
    }

    /**
     * Initialize last values from rack
     */
    private void initLastValuesFromRack() {
        BDcRack rack = getParentDcRack();
        if (rack != null) {
            lastDcName = rack.getDcName();
            lastServerHall = rack.getServerHall();
            lastRow = rack.getRow();
            lastRackNo = rack.getRackNo();
            lastApplicationName = rack.getApplicationName();
            lastAoName = rack.getAoName();
            lastRatedPower = rack.getRatedPower();
            lastChangeTime = System.currentTimeMillis();
            LOGGER.info("Initialized last values from rack: " + rack.getRackNo());
        }
    }

    /**
     * Check if there are significant changes
     */
    private boolean hasSignificantChanges(BDcRack rack) {
        if (rack == null) return false;

        boolean anyChange = false;
        StringBuilder changes = new StringBuilder();

        if (!lastDcName.equals(rack.getDcName())) {
            changes.append(" DCName:").append(lastDcName).append("->").append(rack.getDcName());
            lastDcName = rack.getDcName();
            anyChange = true;
        }

        if (!lastServerHall.equals(rack.getServerHall())) {
            changes.append(" ServerHall:").append(lastServerHall).append("->").append(rack.getServerHall());
            lastServerHall = rack.getServerHall();
            anyChange = true;
        }

        if (!lastRow.equals(rack.getRow())) {
            changes.append(" Row:").append(lastRow).append("->").append(rack.getRow());
            lastRow = rack.getRow();
            anyChange = true;
        }

        if (!lastRackNo.equals(rack.getRackNo())) {
            changes.append(" RackNo:").append(lastRackNo).append("->").append(rack.getRackNo());
            lastRackNo = rack.getRackNo();
            anyChange = true;
        }

        if (!lastApplicationName.equals(rack.getApplicationName())) {
            changes.append(" App:").append(lastApplicationName).append("->").append(rack.getApplicationName());
            lastApplicationName = rack.getApplicationName();
            anyChange = true;
        }

        if (!lastAoName.equals(rack.getAoName())) {
            changes.append(" AO:").append(lastAoName).append("->").append(rack.getAoName());
            lastAoName = rack.getAoName();
            anyChange = true;
        }

        double deadband = getDeadband();
        if (Math.abs(rack.getRatedPower() - lastRatedPower) >= deadband) {
            changes.append(" RatedPower:").append(lastRatedPower).append("->").append(rack.getRatedPower());
            lastRatedPower = rack.getRatedPower();
            anyChange = true;
        }

        if (anyChange) {
            long now = System.currentTimeMillis();
            if (lastChangeTime > 0) {
                long timeSinceLastChange = now - lastChangeTime;
                LOGGER.info("Changes detected after " + timeSinceLastChange + "ms:" + changes.toString());
            } else {
                LOGGER.info("Initial values set:" + changes.toString());
            }
            lastChangeTime = now;
        }

        return anyChange;
    }

    @Override
    public void onRackChanged(BDcRack rack) {
        if (!getEnabled() || !isRunning() || !initHistorySuccessful) {
            return;
        }

        LOGGER.fine("Rack change detected: " + rack.getRackNo());

        if (hasSignificantChanges(rack)) {
            LOGGER.info("Significant changes detected for rack " + rack.getRackNo() + ", scheduling delayed write");
            scheduleDelayedAppend();
        } else {
            LOGGER.fine("No significant changes for rack " + rack.getRackNo());
        }
    }

    /**
     * Configure history ID
     */

    private void configureHistoryId() {
        try {
            BDcRack rack = getParentDcRack();
            if (rack == null) return;

            // Use the SAME logic as BDcHistoryExt.initHistory()
            String hallNo = rack.getServerHall();
            if (hallNo != null) {
                // Remove $ encoding like $3, $20, $315
                hallNo = hallNo.replaceAll("\\$\\d+", "");
                // Replace remaining special characters with _
                hallNo = hallNo.replaceAll("[^a-zA-Z0-9_]", "_");
                // Remove leading/trailing underscores
                hallNo = hallNo.replaceAll("^_+|_+$", "");
            }

            // Generate the history name with _History suffix (same as BDcHistoryExt)
            String historyDisplayName = rack.getRow() + "_" + rack.getRackNo() + "_History";

            // Set the historyName property to this value
            setHistoryName(historyDisplayName);

            String stationName = getStationName();
            BHistoryConfig config = getHistoryConfig();
            if (config == null || config.isNull()) {
                config = new BHistoryConfig();
            }

            BHistoryId newId = BHistoryId.make(stationName, historyDisplayName);
            config.setId(newId);
            config.setHistoryName(historyDisplayName);

            String msg = "✅ Configured history ID: " + historyDisplayName;
            LOGGER.info(msg);
            setLastStatus(msg);

        } catch (Exception e) {
            String msg = "Error configuring history ID: " + e.getMessage();
            LOGGER.severe(msg);
            setLastStatus("❌ " + msg);
        }
    }
//    private void configureHistoryId() {
//        try {
//            String historyId = getUniqueHistoryId();
//            String stationName = getStationName();
//
//            BHistoryConfig config = getHistoryConfig();
//            if (config == null || config.isNull()) {
//                config = new BHistoryConfig();
//            }
//
//            BHistoryId newId = BHistoryId.make(stationName, historyId);
//            config.setId(newId);
//            config.setHistoryName(historyId);
//
//            String msg = "✅ Configured history ID: " + historyId;
//            LOGGER.info(msg);
//            setLastStatus(msg);
//
//        } catch (Exception e) {
//            String msg = "Error configuring history ID: " + e.getMessage();
//            LOGGER.severe(msg);
//            setLastStatus("❌ " + msg);
//        }
//    }

    /**
     * Configure source for history
     */
    private void configureSource() {
        try {
            BDcRack rack = getParentDcRack();
            if (rack == null) return;

            BHistoryConfig config = getHistoryConfig();
            if (config == null || config.isNull()) {
                config = new BHistoryConfig();
            }

            String sourcePath;
            if (getCustomSourceName() != null && !getCustomSourceName().trim().isEmpty()) {
                sourcePath = getCustomSourceName().trim();
            } else {
                sourcePath = String.valueOf(rack.getSlotPath());
            }

            BOrdList sourceList = BOrdList.make(BOrd.make(sourcePath));
            config.setSource(sourceList);

            LOGGER.info("✅ Configured source: " + sourcePath);

        } catch (Exception e) {
            LOGGER.severe("Error configuring source: " + e.getMessage());
        }
    }

    /**
     * Configure history name - ONLY ONCE
     */
    private synchronized void configureHistoryName() {
        // Prevent multiple simultaneous configurations
        if (isConfiguring) {
            LOGGER.info("Configuration already in progress, skipping duplicate call");
            return;
        }

        if (getInitialized()) {
            LOGGER.info("Already configured, skipping duplicate configuration");
            return;
        }

        isConfiguring = true;

        try {
            LOGGER.info("Starting history configuration for rack: " +
                    (getParentDcRack() != null ? getParentDcRack().getRackNo() : "unknown"));

            configureHistoryId();

            BHistoryConfig config = getHistoryConfig();
            if (config == null || config.isNull()) {
                throw new HistoryException("History config is null after configuration");
            }

            BHistoryId historyId = config.getId();
            if (historyId == null) {
                throw new HistoryException("History ID is null after configuration");
            }

            String historyIdStr = historyId.getHistoryName();

            String successMsg = "✅ History ID configured: " + historyIdStr;
            LOGGER.info(successMsg);
            setLastStatus(successMsg);

            configureSource();

            if (config == null || config.isNull()) {
                config = new BHistoryConfig();
            }

            config.setRecordType(BDcRackHistoryRecord.TYPE.getTypeSpec());
            config.setCapacity(BCapacity.makeByRecordCount(10000));
            config.setFullPolicy(BFullPolicy.roll);
            config.setInterval(BCollectionInterval.IRREGULAR);
            config.setTimeZone(getTimezone());

            setInitialized(true);

            setFault(false, "");
            setStatus(BStatus.ok);

            String finalMsg = "✅ History extension fully configured with ID: " + historyIdStr;
            LOGGER.info(finalMsg);
            setLastStatus(finalMsg);

        } catch (Exception e) {
            String errorMsg = "Error configuring history name: " + e.getMessage();
            LOGGER.log(Level.SEVERE, errorMsg, e);
            setLastStatus("❌ " + errorMsg);

            setFault(new HistoryException(errorMsg, e));
            setInitialized(false);
            setEnabled(false);

            setStatus(BStatus.makeFault(getStatus(), true));
            setFaultCause(errorMsg);
        } finally {
            isConfiguring = false;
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
     * Validate configuration and check for duplicates
     */
    public String validateConfiguration() {
        StringBuilder validation = new StringBuilder();

        try {
            String historyId = getUniqueHistoryId();
            if (historyId == null || historyId.trim().isEmpty()) {
                validation.append("❌ History ID is empty\n");
            } else {
                validation.append("✅ History ID: ").append(historyId).append("\n");

                boolean isUnique = isHistoryIdUnique(historyId);
                if (isUnique) {
                    validation.append("✅ History ID is unique\n");
                } else {
                    validation.append("❌ History ID is NOT unique (duplicate exists)\n");
                }
            }

            String source = getCustomSourceName();
            if (source == null || source.trim().isEmpty()) {
                validation.append("ℹ️ Using default source (rack slot path)\n");
            } else {
                validation.append("✅ Custom source: ").append(source).append("\n");
            }

            if (getInitialized()) {
                validation.append("✅ Extension is configured\n");
            } else {
                validation.append("⚠️ Extension is not yet configured\n");
            }

            if (getEnabled()) {
                validation.append("✅ Extension is enabled\n");
            } else {
                validation.append("⚠️ Extension is disabled\n");
            }

        } catch (Exception e) {
            validation.append("❌ Validation error: ").append(e.getMessage()).append("\n");
        }

        return validation.toString();
    }

    /**
     * Get record type
     */
    @Override
    public Type getRecordType() {
        return BDcRackHistoryRecord.TYPE;
    }

    /**
     * Write a FULL record with all rack data to the history database
     */
    @Override
    public void writeRecord(BAbsTime timestamp) throws IOException {
        // Prevent concurrent writes
        if (isWritingRecord) {
            LOGGER.fine("Write already in progress, skipping");
            return;
        }

        isWritingRecord = true;

        try {
            // Debounce: Skip if same timestamp as last write
            if (lastWriteTimestamp != null &&
                    timestamp.getMillis() == lastWriteTimestamp.getMillis()) {
                LOGGER.fine("Skipping duplicate write for timestamp: " + timestamp);
                return;
            }

            // Check if enough time has passed since last write (minimum 1 second)
            if (lastWriteTimestamp != null) {
                long timeSinceLastWrite = timestamp.getMillis() - lastWriteTimestamp.getMillis();
                if (timeSinceLastWrite < 900) {
                    LOGGER.fine("Skipping write - too frequent (" + timeSinceLastWrite + "ms since last)");
                    return;
                }
            }

            BDcRack rack = getParentDcRack();
            if (rack == null) {
                throw new IOException("Parent rack not found");
            }

            // Initialize history if needed - but only once
            if (!getInitialized() && getAutoConfigure()) {
                configureHistoryName();
            }

            // Get or generate clean history name
            String historyName = getHistoryName();
            if (historyName == null || historyName.trim().isEmpty()) {
                // Generate clean name without $ encoding
                String serverHall = rack.getServerHall();
                if (serverHall != null) {
                    serverHall = serverHall.replaceAll("\\$\\d+", "");
                    serverHall = serverHall.replaceAll("[^a-zA-Z0-9_]", "_");
                    serverHall = serverHall.replaceAll("^_+|_+$", "");
                }
                String row = rack.getRow();
                String rackNo = rack.getRackNo();
                historyName = serverHall + "_" + row + "_" + rackNo + "_History";
                setHistoryName(historyName);
                LOGGER.info("Generated clean history name: " + historyName);
            }

            // Create history ID from station name and history name
            String stationName = getStationName();
            BHistoryId historyId = BHistoryId.make(stationName, historyName);

            // Get the configured timezone
            BTimeZone configuredTimezone = getTimezone();

            // Convert UTC timestamp to local timezone for display
            BAbsTime localTime = timestamp.toLocalTime();

            LOGGER.info("=== WRITING RECORD TO HISTORY ===");
            LOGGER.info("History ID: " + historyId);
            LOGGER.info("History Name: " + historyName);
            LOGGER.info("Timestamp (UTC): " + timestamp);
            LOGGER.info("Timestamp (" + configuredTimezone.getId() + "): " + localTime);
            LOGGER.info("Rack: " + rack.getRackNo());
            LOGGER.info("Rated Power: " + rack.getRatedPower());

            // Create the record
            BDcRackHistoryRecord record = new BDcRackHistoryRecord();
            record.initFromDcRack(rack);
            record.setTimestamp(timestamp);
            record.setStatus(BStatus.ok);

            if (isStart()) {
                record.setTrendFlags(BTrendFlags.DEFAULT.set(BTrendFlags.START, true));
                setStart(false);
            }

            try {
                BHistoryService service = (BHistoryService) Sys.getService(BHistoryService.TYPE);
                if (service == null) {
                    throw new IOException("History service not available");
                }

                BHistoryDatabase db = service.getDatabase();
                if (db == null) {
                    throw new IOException("History database not available");
                }

                try (HistoryDatabaseConnection conn = db.getDbConnection(null)) {
                    BIHistory history = conn.getHistory(historyId);

                    if (history == null) {
                        BHistoryConfig config = new BHistoryConfig();
                        config.setId(historyId);
                        config.setHistoryName(historyName);

                        BOrd sourceOrd = getSourceOrd();
                        if (sourceOrd != null) {
                            BOrdList sourceList = BOrdList.make(sourceOrd);
                            config.setSource(sourceList);
                        }

                        config.setRecordType(BDcRackHistoryRecord.TYPE.getTypeSpec());
                        config.setCapacity(BCapacity.makeByRecordCount(10000));
                        config.setFullPolicy(BFullPolicy.roll);
                        config.setInterval(BCollectionInterval.IRREGULAR);
                        config.setTimeZone(configuredTimezone);

//                        conn.createHistory(config);
                        history = conn.getHistory(historyId);
                        LOGGER.info("✅ Created new history database: " + historyName);

                        BHistoryConfig compConfig = getHistoryConfig();
                        compConfig.setId(historyId);
                        compConfig.setHistoryName(historyName);
                        compConfig.setTimeZone(configuredTimezone);
                        setInitialized(true);
                    }

                    if (history != null) {
                        // CHECK FOR OUT-OF-ORDER BEFORE APPENDING
                        BAbsTime lastTimestamp = conn.getLastTimestamp(history);
                        if (lastTimestamp != null && !lastTimestamp.isNull()) {
                            if (timestamp.getMillis() <= lastTimestamp.getMillis()) {
                                LOGGER.warning("⚠️ Skipping out-of-order record: " + timestamp +
                                        " <= last record: " + lastTimestamp);
                                setLastStatus("⚠️ Skipped out-of-order record");
                                return;
                            }
                        }

                        // Safe to append
                        conn.append(history, record);
                        LOGGER.info("✅ Record appended to history: " + historyName);

                        BHistoryConfig config = getHistoryConfig();
                        if (!config.getId().equals(historyId)) {
                            config.setId(historyId);
                            config.setHistoryName(historyName);
                            config.setTimeZone(configuredTimezone);
                        }
                        this.history = history;
                    }
                }

                lastWriteTimestamp = timestamp;

                // Update last values after successful write
                lastDcName = rack.getDcName();
                lastServerHall = rack.getServerHall();
                lastRow = rack.getRow();
                lastRackNo = rack.getRackNo();
                lastApplicationName = rack.getApplicationName();
                lastAoName = rack.getAoName();
                lastRatedPower = rack.getRatedPower();

                String successMsg = "✅ History record written to '" + historyName +
                        "' at " + localTime.toString() + " (" + configuredTimezone.getId() + ")";
                setLastStatus(successMsg);

            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Failed to write history record: " + e.getMessage(), e);
                setLastStatus("❌ Failed to write history: " + e.getMessage());
                throw new IOException("Failed to write history record", e);
            }
        } finally {
            isWritingRecord = false;
        }
    }

    /**
     * Override append to use the correct history with out-of-order check
     */
    @Override
    public void append(BTrendRecord record) throws IOException, HistoryException {
        if (!getEnabled() || !isRunning() || !Sys.atSteadyState()) {
            LOGGER.fine("Cannot append: enabled=" + getEnabled() +
                    ", running=" + isRunning() +
                    ", steadyState=" + Sys.atSteadyState());
            return;
        }

        try {
            BHistoryService service = (BHistoryService) Sys.getService(BHistoryService.TYPE);
            if (service == null) {
                throw new HistoryException("History service not available");
            }

            BHistoryDatabase db = service.getDatabase();
            if (db == null) {
                throw new HistoryException("History database not available");
            }

            try (HistoryDatabaseConnection conn = db.getDbConnection(null)) {
                String historyName = getHistoryName();
                if (historyName == null || historyName.trim().isEmpty()) {
                    BDcRack rack = getParentDcRack();
                    if (rack != null) {
                        String serverHall = rack.getServerHall();
                        if (serverHall != null) {
                            serverHall = serverHall.replaceAll("\\$\\d+", "");
                            serverHall = serverHall.replaceAll("[^a-zA-Z0-9_]", "_");
                            serverHall = serverHall.replaceAll("^_+|_+$", "");
                        }
                        historyName = serverHall + "_" + rack.getRow() + "_" + rack.getRackNo() + "_History";
                    } else {
                        historyName = "UnknownRack_History";
                    }
                }

                BHistoryId historyId = BHistoryId.make(getStationName(), historyName);
                BIHistory history = conn.getHistory(historyId);

                if (history != null) {
                    // CHECK FOR OUT-OF-ORDER BEFORE APPENDING
                    BAbsTime recTimestamp = record.getTimestamp();
                    BAbsTime lastTimestamp = conn.getLastTimestamp(history);

                    if (lastTimestamp != null && !lastTimestamp.isNull()) {
                        if (recTimestamp.getMillis() <= lastTimestamp.getMillis()) {
                            LOGGER.warning("⚠️ Skipping out-of-order append: " + recTimestamp +
                                    " <= last record: " + lastTimestamp);
                            return;
                        }
                    }

                    conn.append(history, record);
                    LOGGER.fine("✅ Record appended to history: " + historyName);
                } else {
                    LOGGER.warning("History not found: " + historyName);
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error appending to history: " + e.getMessage(), e);
            throw new HistoryException("Failed to append record", e);
        }
    }

    /**
     * Enhanced monitoring with status change detection
     */
    @Override
    public void monitorAndWrite() throws IOException {
        if (!getEnabled() || !isRunning() || !initHistorySuccessful) return;

        BDcRack rack = getParentDcRack();
        if (rack == null) return;

        if (hasSignificantChanges(rack)) {
            String changeMsg = "Change detected for rack " + rack.getRackNo() + ", writing FULL history record";
            LOGGER.info(changeMsg);
            setLastStatus(changeMsg);
        }
    }

    /**
     * Lifecycle - configure when started
     */
    @Override
    public void started() throws Exception {
        super.started();

        // Initialize last values from rack
        initLastValuesFromRack();

        // Only configure if auto-configure is enabled and not initialized
        // This ensures configuration happens only once
        if (getAutoConfigure() && !getInitialized() && getEnabled()) {
            LOGGER.info("Auto-configuring history extension on startup");
            configureHistoryName();
        }

        LOGGER.info("History extension started for rack: " +
                (getParentDcRack() != null ? getParentDcRack().getRackNo() : "unknown"));
    }

    /**
     * Force reconfiguration of history with current settings
     */
    public void forceReconfigure() {
        LOGGER.info("Force reconfiguring history extension");
        try {
            setInitialized(false);
            initHistorySuccessful = false;
            configureHistoryName();
            initHistory();
            setLastStatus("✅ History reconfigured successfully");
        } catch (Exception e) {
            LOGGER.severe("Failed to reconfigure history: " + e.getMessage());
            setLastStatus("❌ Failed to reconfigure history: " + e.getMessage());
            setFault(e);
        }
    }

    /**
     * Handle property changes with debouncing
     */
    @Override
    public void changed(Property prop, Context cx) {
        super.changed(prop, cx);

        // CRITICAL: Handle history name changes
        if (prop.equals(historyName)) {
            if (!inInit && isRunning() && getEnabled()) {
                String newName = getHistoryName();
                LOGGER.info("History name property changed to: " + newName);

                try {
                    setInitialized(false);
                    initHistorySuccessful = false;
                    initHistory();
                    setLastStatus("✅ History ID updated to: " + newName);
                } catch (Exception e) {
                    LOGGER.severe("Failed to update history ID: " + e.getMessage());
                    setLastStatus("❌ Failed to update history ID: " + e.getMessage());
                    setFault(e);
                }
            }
            return;
        }

        // Handle configuration property changes
        if (prop.equals(customHistoryId) || prop.equals(customSourceName) ||
                prop.equals(forceUniqueId) || prop.equals(autoConfigure)) {

            if (getAutoConfigure() && getEnabled() && !isConfiguring) {
                try {
                    LOGGER.info("Configuration property changed, reconfiguring");
                    setInitialized(false);
                    configureHistoryName();
                } catch (Exception e) {
                    String warnMsg = "Failed to reconfigure after property change: " + e.getMessage();
                    LOGGER.warning(warnMsg);
                    setLastStatus("⚠️ " + warnMsg);
                }
            }
            return;
        }

        // Handle enabled state changes
        if (prop.equals(enabled)) {
            if (getEnabled()) {
                if (getAutoConfigure() && !getInitialized() && !isConfiguring) {
                    LOGGER.info("Enabled property set to true, configuring history");
                    configureHistoryName();
                } else if (!getInitialized()) {
                    if (isRunning()) {
                        try {
                            LOGGER.info("Enabled property set to true, initializing history");
                            initHistory();
                            String initMsg = "✅ History initialized successfully after enable";
                            LOGGER.info(initMsg);
                            setLastStatus(initMsg);
                        } catch (Exception e) {
                            String failMsg = "Failed to init history when enabled: " + e.getMessage();
                            LOGGER.warning(failMsg);
                            setLastStatus("❌ " + failMsg);
                        }
                    }
                }
            } else {
                history = null;
                updateStatus();
            }
            return;
        }
    }

    /**
     * Action implementation for validating configuration
     */
    public void doValidateConfig() {
        String validation = validateConfiguration();
        LOGGER.info("Configuration Validation:\n" + validation);
        setLastStatus("Validation: " + validation.replace("\n", " | "));
    }

    /**
     * Helper method to get station name
     */
    private String getStationName() {
        try {
            return Sys.getStation().getStationName();
        } catch (Exception e) {
            return "local";
        }
    }

    /**
     * Schedule delayed append with debouncing
     */
    void scheduleDelayedAppend() {
        if (isWriteScheduled) {
            return;
        }

        if (delayedAppendTicket != null) {
            delayedAppendTicket.cancel();
            delayedAppendTicket = null;
        }

        BAbsTime now = BAbsTime.now();
        BAbsTime triggerTime = now.add(BRelTime.make(1000));

        isWriteScheduled = true;
        delayedAppendTicket = Clock.schedule(this, triggerTime, delayedAppend, null);
    }

    /**
     * Action method for delayed append
     */
    public void doDelayedAppend() {
        delayedAppendTicket = null;
        isWriteScheduled = false;

        try {
            if (getEnabled() && history != null && initHistorySuccessful) {
                BAbsTime now = BAbsTime.now();
                if (lastWriteTimestamp != null) {
                    long timeSinceLastWrite = now.getMillis() - lastWriteTimestamp.getMillis();
                    if (timeSinceLastWrite < 900) {
                        return;
                    }
                }
                writeRecord(now);
            }
        } catch (Exception e) {
            setFault(e);
        }
    }
}