package com.kedtech.sbicsvimport;

import com.tridium.sys.station.BStationSaveJob;

import javax.baja.job.BIJobService;
import javax.baja.naming.BOrd;
import javax.baja.nre.annotations.NiagaraProperty;
import javax.baja.nre.annotations.NiagaraType;
import javax.baja.sys.*;
import javax.baja.user.BUser;
import java.util.Hashtable;
import java.util.logging.Level;
import java.util.logging.Logger;

@NiagaraType

@NiagaraProperty(
        name = "dcName",
        type = "String",
        defaultValue = "BString.DEFAULT",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "serverHall",
        type = "String",
        defaultValue = "BString.DEFAULT",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "row",
        type = "String",
        defaultValue = "BString.DEFAULT",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "rackNo",
        type = "String",
        defaultValue = "BString.DEFAULT",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "applicationName",
        type = "String",
        defaultValue = "BString.DEFAULT",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "aoName",
        type = "String",
        defaultValue = "BString.DEFAULT",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "ratedPower",
        type = "double",
        defaultValue = "0.0",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "lastUpdated",
        type = "BAbsTime",
        defaultValue = "BAbsTime.DEFAULT",
        flags = Flags.SUMMARY | Flags.READONLY
)
@NiagaraProperty(
        name = "updatedBy",
        type = "String",
        defaultValue = "BString.DEFAULT",
        flags = Flags.SUMMARY | Flags.READONLY
)
public class BDcRack extends BComponent {

    // ============ STATIC PROPERTIES ============
    public static final Property dcName = newProperty(Flags.SUMMARY, BString.DEFAULT, null);
    public static final Property serverHall = newProperty(Flags.SUMMARY, BString.DEFAULT, null);
    public static final Property row = newProperty(Flags.SUMMARY, BString.DEFAULT, null);
    public static final Property rackNo = newProperty(Flags.SUMMARY, BString.DEFAULT, null);
    public static final Property applicationName = newProperty(Flags.SUMMARY, BString.DEFAULT, null);
    public static final Property aoName = newProperty(Flags.SUMMARY, BString.DEFAULT, null);
    public static final Property ratedPower = newProperty(Flags.SUMMARY, 0.0, null);
    public static final Property lastUpdated = newProperty(Flags.SUMMARY | Flags.READONLY, BAbsTime.DEFAULT, null);
    public static final Property updatedBy = newProperty(Flags.SUMMARY | Flags.READONLY, BString.DEFAULT, null);

    // ============ TYPE ============
    public static final Type TYPE = Sys.loadType(BDcRack.class);

    // ============ LOGGER ============
    private static final Logger LOGGER = Logger.getLogger("BDcRack");

    // ============ CONSTRUCTOR ============
    public BDcRack() {
        super();
        setLastUpdated(BAbsTime.now());
        setUpdatedBy(getCurrentUserName());
    }

    // ============ GETTERS/SETTERS ============
    public String getDcName() { return getString(dcName); }
    public void setDcName(String v) { setString(dcName, v, null); }

    public String getServerHall() { return getString(serverHall); }
    public void setServerHall(String v) { setString(serverHall, v, null); }

    public String getRow() { return getString(row); }
    public void setRow(String v) { setString(row, v, null); }

    public String getRackNo() { return getString(rackNo); }
    public void setRackNo(String v) { setString(rackNo, v, null); }

    public String getApplicationName() { return getString(applicationName); }
    public void setApplicationName(String v) { setString(applicationName, v, null); }

    public String getAoName() { return getString(aoName); }
    public void setAoName(String v) { setString(aoName, v, null); }

    public double getRatedPower() { return getDouble(ratedPower); }
    public void setRatedPower(double v) { setDouble(ratedPower, v, null); }

    public BAbsTime getLastUpdated() { return (BAbsTime) get(lastUpdated); }
    public void setLastUpdated(BAbsTime v) { set(lastUpdated, v, null); }

    public String getUpdatedBy() { return getString(updatedBy); }
    public void setUpdatedBy(String v) { setString(updatedBy, v, null); }

    // ============ AUDIT METHODS ============
    private String getCurrentUserName() {
        try {
            BUser user = BUser.getCurrentAuthenticatedUser();
            return user != null ? user.getUsername() : "system";
        } catch (Exception e) {
            return "unknown";
        }
    }

    private void updateAuditFields() {
        setLastUpdated(BAbsTime.now());
        setUpdatedBy(getCurrentUserName());
    }

    public void updateAuditFields(String userName) {
        setLastUpdated(BAbsTime.now());
        if (userName != null && !userName.isEmpty()) {
            setUpdatedBy(userName);
        } else {
            setUpdatedBy(getCurrentUserName());
        }
    }

    // ============ CORE INIT METHOD ============

    // Map to store extra fields (if any)
    private Hashtable<String, String> extraFields = new Hashtable<>();

    public void initFromCSV(String[] csvData) {
        if (csvData == null) {
            LOGGER.warning("CSV data is null");
            return;
        }

        LOGGER.info("Initializing rack with " + csvData.length + " columns");

        // Define expected columns (7 columns now)
        String[] columnNames = {
                "dcName",           // 0
                "serverHall",       // 1
                "row",              // 2
                "rackNo",           // 3
                "applicationName",  // 4
                "aoName",           // 5
                "ratedPower"        // 6
        };

        // Process each column
        for (int i = 0; i < csvData.length; i++) {
            String value = csvData[i];
            if (value == null) continue;

            value = value.trim();

            if (i < columnNames.length) {
                // Known column - map to property
                switch (i) {
                    case 0: setDcName(value); break;
                    case 1: setServerHall(value); break;
                    case 2: setRow(value); break;
                    case 3: setRackNo(value); break;
                    case 4: setApplicationName(value); break;
                    case 5: setAoName(value); break;
                    case 6:
                        try { setRatedPower(Double.parseDouble(value)); }
                        catch (NumberFormatException e) { LOGGER.warning("Invalid rated power"); }
                        break;
                }
            } else {
                // Unknown column - store in extra fields map
                extraFields.put("column_" + i, value);
                LOGGER.fine("Stored extra column " + i + ": " + value);
            }
        }

        // Update audit fields
        updateAuditFields();

        LOGGER.info("Rack initialized: " + getRackNo() +
                " with " + csvData.length + " columns (" +
                extraFields.size() + " extra fields)");
    }

    // Method to get extra field values
    public String getExtraField(int columnIndex) {
        return extraFields.get("column_" + columnIndex);
    }

    public Hashtable<String, String> getAllExtraFields() {
        return new Hashtable<>(extraFields);
    }

    /**
     * Initialize from CSV with user info
     */
    public void initFromCSV(String[] csvData, String userName) {
        initFromCSV(csvData);
        if (userName != null && !userName.isEmpty()) {
            setUpdatedBy(userName);
            setLastUpdated(BAbsTime.now());
        }
    }

    /**
     * Initialize from CSV with user info and notes
     */
    public void initFromCSV(String[] csvData, String userName, String notes) {
        initFromCSV(csvData, userName);
        LOGGER.info("Rack updated by " + userName + (notes != null ? ": " + notes : ""));
    }

    // ============ UTILITY METHODS ============

    public String getDisplaySummary() {
        return String.format("%s - Rack %s (%s) - Rated: %.1f kW - Updated: %s by %s",
                getDcName(), getRackNo(), getApplicationName(),
                getRatedPower(),
                getLastUpdated().toString(), getUpdatedBy());
    }

    public Hashtable<String, Object> getPropertiesHash() {
        Hashtable<String, Object> hash = new Hashtable<>();
        hash.put("dcName", getDcName());
        hash.put("serverHall", getServerHall());
        hash.put("row", getRow());
        hash.put("rackNo", getRackNo());
        hash.put("applicationName", getApplicationName());
        hash.put("aoName", getAoName());
        hash.put("ratedPower", getRatedPower());
        hash.put("lastUpdated", getLastUpdated().toString());
        hash.put("updatedBy", getUpdatedBy());
        return hash;
    }

    // ============ HISTORY EXTENSION METHODS ============

    /**
     * Find the history extension on this rack
     */
    public BDcRackValueChangedExt findHistoryExtension() {
        for (Property prop : getProperties()) {
            Object value = get(prop);
            if (value instanceof BDcRackValueChangedExt) {
                return (BDcRackValueChangedExt) value;
            }
        }
        return null;
    }

    /**
     * Add history extension to this rack
     */
    public BDcRackValueChangedExt addHistoryExtension(boolean autoConfigure, double deadband) {
        try {
            // Check if already exists
            BDcRackValueChangedExt existing = findHistoryExtension();
            if (existing != null) {
                LOGGER.info("History extension already exists on rack: " + getRackNo());
                return existing;
            }

            // Create new extension
            BDcRackValueChangedExt ext = new BDcRackValueChangedExt();
            ext.setAutoConfigure(autoConfigure);
            ext.setDeadband(deadband);
            ext.setEnabled(true);

            // Add to rack
            String slotName = "history";
            int counter = 1;
            while (get(slotName) != null) {
                slotName = "history" + counter;
                counter++;
            }

            add(slotName, ext);
            LOGGER.info("✅ Added history extension to rack: " + getRackNo());

            return ext;

        } catch (Exception e) {
            LOGGER.warning("Error adding history extension: " + e.getMessage());
            return null;
        }
    }

    /**
     * Write a history record for this rack
     */
    public void writeHistoryRecord() {
        BDcRackValueChangedExt ext = findHistoryExtension();
        if (ext != null && ext.getEnabled()) {
            try {
                ext.writeRecord(BAbsTime.now());
                LOGGER.fine("History record written for rack: " + getRackNo());
            } catch (Exception e) {
                LOGGER.warning("Failed to write history record for rack " + getRackNo() +
                        ": " + e.getMessage());
            }
        } else {
            LOGGER.fine("History extension not enabled for rack: " + getRackNo());
        }
    }

    public boolean hasHistoryExtension() {
        return findHistoryExtension() != null;
    }

    /**
     * Write a history record with specific timestamp
     */
    public void writeRecord(BAbsTime timestamp) {
        BDcRackValueChangedExt ext = findHistoryExtension();
        if (ext != null && ext.getEnabled()) {
            try {
                BAbsTime now = BAbsTime.now();
                ext.writeRecord(now);
                LOGGER.fine("History record written for rack: " + getRackNo() + " at " + timestamp);
            } catch (Exception e) {
                LOGGER.warning("Failed to write history record for rack " + getRackNo() +
                        ": " + e.getMessage());
            }
        }
    }

    // In BDcRack.java
    public void ensureHistoryEnabled(boolean shouldBeEnabled) {
        BDcRackValueChangedExt ext = findHistoryExtension();

        if (shouldBeEnabled) {
            if (ext == null) {
                // Create new extension
                ext = new BDcRackValueChangedExt();
                ext.setAutoConfigure(true);
                ext.setDeadband(0.5);
                ext.setEnabled(true);

                // Add to rack
                String slotName = "history";
                int counter = 1;
                while (get(slotName) != null) {
                    slotName = "history" + counter;
                    counter++;
                }
                add(slotName, ext);
                LOGGER.info("✅ History extension added to rack: " + getRackNo());
            } else if (!ext.getEnabled()) {
                ext.setEnabled(true);
                LOGGER.info("✅ History extension enabled for rack: " + getRackNo());
            }
        } else {
            if (ext != null && ext.getEnabled()) {
                ext.setEnabled(false);
                LOGGER.info("History extension disabled for rack: " + getRackNo());
            }
        }
    }

    // Also add a method to write history records when data changes
//    public void recordHistoryIfEnabled() {
//        if (!hasHistoryExtension()) return;
//
//        BDcRackValueChangedExt ext = findHistoryExtension();
//        if (ext != null && ext.getEnabled()) {
//            try {
//                ext.writeRecord(BAbsTime.now());
//                LOGGER.fine("History recorded for rack: " + getRackNo());
//            } catch (Exception e) {
//                LOGGER.warning("Failed to write history: " + e.getMessage());
//            }
//        }
//    }

    public void recordHistoryIfEnabled() {
        if (!hasHistoryExtension()) return;

        BDcRackValueChangedExt ext = findHistoryExtension();
        if (ext != null && ext.getEnabled()) {
            try {
                // Create a history record with ALL current values
                BDcRackHistoryRecord record = new BDcRackHistoryRecord();
                record.initFromDcRack(this);  // This captures all properties
                record.setTimestamp(BAbsTime.now());

                // Write the single record
                ext.writeRecord(BAbsTime.now());
                LOGGER.fine("History recorded for rack: " + getRackNo());
            } catch (Exception e) {
                LOGGER.warning("Failed to write history: " + e.getMessage());
            }
        }
    }

    @Override
    public void changed(Property prop, Context cx) {
        super.changed(prop, cx);

        if (cx == Context.decoding || !isRunning()) {
            return;
        }

        // Automatically record history when important properties change
//        if (prop == ratedPower || prop == applicationName || prop == aoName) {
//            recordHistoryIfEnabled();
//        }

        // Ignore during decoding and if not running
//        if (cx == Context.decoding || !isRunning()) {
//            return;
//        }
//
//        // Notify the history extension (if any) about the change
//        BDcRackValueChangedExt ext = findHistoryExtension();
//        if (ext != null && ext.getEnabled()) {
//            ext.onRackChanged(this);
//        }
    }

    
    // ============ LIFECYCLE ============
    @Override
    public void started() throws Exception {
        super.started();
        LOGGER.info("BDcRack started: " + getRackNo());

//        BDcRackValueChangedExt ext = findHistoryExtension();
//
//        // If not found, create it now (after component is fully loaded)
//        if (ext == null) {
//            ext = new BDcRackValueChangedExt();
//            ext.setAutoConfigure(true);
//            ext.setDeadband(0.5);
//            ext.setEnabled(true);
//
//            String slotName = "history";
//            int counter = 1;
//            while (get(slotName) != null) {
//                slotName = "history" + counter;
//                counter++;
//            }
//
//            add(slotName, ext);
//            LOGGER.info("✅ History extension added during startup for rack: " + getRackNo());
//
//            // Force save to persist the extension
//            forceSaveStation();
//        } else {
//            LOGGER.info("History extension already exists for rack: " + getRackNo());
//        }
        
        // Find the BPDUImporterConfig instance in the station
        BPDUImporterConfig config = findImporterConfig();
        if (config != null && config.getHistoryEnabled()) {
            ensureHistoryEnabled(true);
        }

        forceSaveStation();
    }

    private void forceSaveStation() {
        try {
            LOGGER.info("=== FORCING STATION SAVE ===");

            // Method 1: Using BStationSaveJob (standard Niagara 4 way)
            BIJobService jobService = (BIJobService) Sys.getService(BIJobService.TYPE);
            if (jobService != null) {
                BStationSaveJob saveJob = new BStationSaveJob();
                // Optionally set defrag if needed
                // saveJob.setDefrag(true); // Uncomment if you want defrag on save
                jobService.submit(saveJob, null);
                LOGGER.info("✅ Station save job submitted successfully via BStationSaveJob");
            } else {
                LOGGER.warning("Job service not available");

                // Method 2: Try to save through station directly (if available)
                try {
                    BStation station = Sys.getStation();
                    if (station != null) {
                        // Use reflection to find save method
                        java.lang.reflect.Method saveMethod = station.getClass().getMethod("save");
                        saveMethod.invoke(station);
                        LOGGER.info("✅ Station saved directly via reflection");
                    }
                } catch (Exception e2) {
                    LOGGER.warning("Direct station save failed: " + e2.getMessage());
                }
            }

            LOGGER.info("=== STATION SAVE COMPLETE ===");

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Error during station save: " + e.getMessage(), e);
        }
    }

    @Override
    public void stopped() throws Exception {
        super.stopped();
        LOGGER.info("BDcRack stopped: " + getRackNo());
    }

    // Add this helper method to find the config
    private BPDUImporterConfig findImporterConfig() {
        try {
            // Look for the config at a known path (adjust this path to match your station setup)
            BOrd configOrd = BOrd.make("station:|slot:/Drivers/DataImport/PDUImporterConfig");
            BComponent comp = (BComponent) configOrd.get();

            if (comp instanceof BPDUImporterConfig) {
                return (BPDUImporterConfig) comp;
            }

            // Alternative: Search through the station for the config component
            // This is slower but more flexible if the path isn't fixed
            BStation station = Sys.getStation();
            if (station != null) {
                return (BPDUImporterConfig) station.get("Drivers/DataImport/PDUImporterConfig");
            }
        } catch (Exception e) {
            LOGGER.fine("Could not find BPDUImporterConfig: " + e.getMessage());
        }
        return null;
    }

    @Override
    public Type getType() { return TYPE; }
}