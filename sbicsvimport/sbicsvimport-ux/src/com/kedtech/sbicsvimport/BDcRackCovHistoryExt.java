package com.kedtech.sbicsvimport;

import javax.baja.history.BStringTrendRecord;
import javax.baja.history.BHistoryRecord;
import javax.baja.nre.annotations.NiagaraProperties;
import javax.baja.nre.annotations.NiagaraProperty;
import javax.baja.nre.annotations.NiagaraType;
import javax.baja.sys.*;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

@NiagaraType
@NiagaraProperties({
        @NiagaraProperty(
                name = "lastDcName",
                type = "String",
                defaultValue = "",
                flags = Flags.TRANSIENT | Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "lastServerHall",
                type = "String",
                defaultValue = "",
                flags = Flags.TRANSIENT | Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "lastRow",
                type = "String",
                defaultValue = "",
                flags = Flags.TRANSIENT | Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "lastRackNo",
                type = "String",
                defaultValue = "",
                flags = Flags.TRANSIENT | Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "lastApplicationName",
                type = "String",
                defaultValue = "",
                flags = Flags.TRANSIENT | Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "lastAoName",
                type = "String",
                defaultValue = "",
                flags = Flags.TRANSIENT | Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "lastRatedPower",
                type = "double",
                defaultValue = "0.0",
                flags = Flags.TRANSIENT | Flags.HIDDEN
        ),
        @NiagaraProperty(
                name = "deadband",
                type = "double",
                defaultValue = "1.0",
                flags = Flags.SUMMARY
        )
})
public abstract class BDcRackCovHistoryExt
        extends BDcHistoryExt
{
    private static final Logger LOGGER = Logger.getLogger("BDcRackCovHistoryExt");

    // Properties FIRST - ALL tracking properties are HIDDEN and TRANSIENT
    public static final Property lastDcName = newProperty(Flags.TRANSIENT | Flags.HIDDEN, "", null);
    public static final Property lastServerHall = newProperty(Flags.TRANSIENT | Flags.HIDDEN, "", null);
    public static final Property lastRow = newProperty(Flags.TRANSIENT | Flags.HIDDEN, "", null);
    public static final Property lastRackNo = newProperty(Flags.TRANSIENT | Flags.HIDDEN, "", null);
    public static final Property lastApplicationName = newProperty(Flags.TRANSIENT | Flags.HIDDEN, "", null);
    public static final Property lastAoName = newProperty(Flags.TRANSIENT | Flags.HIDDEN, "", null);
    public static final Property lastRatedPower = newProperty(Flags.TRANSIENT | Flags.HIDDEN, 0.0, null);
    public static final Property deadband = newProperty(Flags.SUMMARY, 1.0, null);

    // Type LAST
    public static final Type TYPE = Sys.loadType(BDcRackCovHistoryExt.class);

    public BDcRackCovHistoryExt() {
        super();
    }

    @Override
    public Type getType() { return TYPE; }

    // Getters and Setters
    public String getLastDcName() { return getString(lastDcName); }
    public void setLastDcName(String v) { setString(lastDcName, v, null); }

    public String getLastServerHall() { return getString(lastServerHall); }
    public void setLastServerHall(String v) { setString(lastServerHall, v, null); }

    public String getLastRow() { return getString(lastRow); }
    public void setLastRow(String v) { setString(lastRow, v, null); }

    public String getLastRackNo() { return getString(lastRackNo); }
    public void setLastRackNo(String v) { setString(lastRackNo, v, null); }

    public String getLastApplicationName() { return getString(lastApplicationName); }
    public void setLastApplicationName(String v) { setString(lastApplicationName, v, null); }

    public String getLastAoName() { return getString(lastAoName); }
    public void setLastAoName(String v) { setString(lastAoName, v, null); }

    public double getLastRatedPower() { return getDouble(lastRatedPower); }
    public void setLastRatedPower(double v) { setDouble(lastRatedPower, v, null); }

    public double getDeadband() { return getDouble(deadband); }
    public void setDeadband(double v) { setDouble(deadband, v, null); }

    /**
     * Get the record type for this history extension
     */
    @Override
    public Type getRecordType() {
        return BStringTrendRecord.TYPE;
    }

    /**
     * Write a record with current rack values
     */
    @Override
    public void writeRecord(BAbsTime timestamp) throws IOException {
        BDcRack rack = getParentDcRack();
        if (rack == null) {
            LOGGER.warning("Cannot write record - parent rack is null");
            return;
        }

        try {
            // Create a trend record with all rack data
            BStringTrendRecord record = new BStringTrendRecord();
            record.setTimestamp(timestamp);

            // Format all data into a single string record
            StringBuilder data = new StringBuilder();
            data.append("DC:").append(rack.getDcName())
                    .append("|Hall:").append(rack.getServerHall())
                    .append("|Row:").append(rack.getRow())
                    .append("|Rack:").append(rack.getRackNo())
                    .append("|App:").append(rack.getApplicationName())
                    .append("|AO:").append(rack.getAoName())
                    .append("|Rated:").append(rack.getRatedPower());

            record.setValue(data.toString());

            // Append to history
            append(record);

            LOGGER.fine("Record written for rack: " + rack.getRackNo());

        } catch (Exception e) {
            LOGGER.severe("Failed to write record: " + e.getMessage());
            throw new IOException("Failed to write history record", e);
        }
    }

    /**
     * Check if string value has changed
     */
    protected boolean hasStringChanged(String oldValue, String newValue) {
        if (oldValue == null && newValue == null) return false;
        if (oldValue == null) return true;
        if (newValue == null) return true;
        return !oldValue.equals(newValue);
    }

    /**
     * Check if rated power has changed significantly
     */
    protected boolean hasRatedPowerChanged(double oldValue, double newValue) {
        if (oldValue == 0 && newValue != 0) return true; // First time
        return Math.abs(newValue - oldValue) >= getDeadband();
    }

    /**
     * Monitor and write records on change - monitors ALL fields
     */
    public void monitorAndWrite() throws IOException {
        if (!getEnabled() || !isRunning()) {
            LOGGER.fine("monitorAndWrite skipped: enabled=" + getEnabled() +
                    ", running=" + isRunning());
            return;
        }

        BDcRack rack = getParentDcRack();
        if (rack == null) {
            LOGGER.warning("Parent rack is null");
            return;
        }

        // Get current values from rack
        String currentDcName = rack.getDcName();
        String currentServerHall = rack.getServerHall();
        String currentRow = rack.getRow();
        String currentRackNo = rack.getRackNo();
        String currentApplicationName = rack.getApplicationName();
        String currentAoName = rack.getAoName();
        double currentRatedPower = rack.getRatedPower();

        boolean shouldWrite = false;
        StringBuilder changes = new StringBuilder();

        // Check each field for changes
        if (hasStringChanged(getLastDcName(), currentDcName)) {
            shouldWrite = true;
            changes.append("DC Name: ").append(getLastDcName())
                    .append(" -> ").append(currentDcName).append("; ");
            setLastDcName(currentDcName);
        }

        if (hasStringChanged(getLastServerHall(), currentServerHall)) {
            shouldWrite = true;
            changes.append("Server Hall: ").append(getLastServerHall())
                    .append(" -> ").append(currentServerHall).append("; ");
            setLastServerHall(currentServerHall);
        }

        if (hasStringChanged(getLastRow(), currentRow)) {
            shouldWrite = true;
            changes.append("Row: ").append(getLastRow())
                    .append(" -> ").append(currentRow).append("; ");
            setLastRow(currentRow);
        }

        if (hasStringChanged(getLastRackNo(), currentRackNo)) {
            shouldWrite = true;
            changes.append("Rack No: ").append(getLastRackNo())
                    .append(" -> ").append(currentRackNo).append("; ");
            setLastRackNo(currentRackNo);
        }

        if (hasStringChanged(getLastApplicationName(), currentApplicationName)) {
            shouldWrite = true;
            changes.append("Application: ").append(getLastApplicationName())
                    .append(" -> ").append(currentApplicationName).append("; ");
            setLastApplicationName(currentApplicationName);
        }

        if (hasStringChanged(getLastAoName(), currentAoName)) {
            shouldWrite = true;
            changes.append("AO Name: ").append(getLastAoName())
                    .append(" -> ").append(currentAoName).append("; ");
            setLastAoName(currentAoName);
        }

        if (hasRatedPowerChanged(getLastRatedPower(), currentRatedPower)) {
            shouldWrite = true;
            changes.append("Rated Power: ").append(getLastRatedPower())
                    .append(" -> ").append(currentRatedPower).append(" kW; ");
            setLastRatedPower(currentRatedPower);
        }

        if (shouldWrite) {
            LOGGER.info("Changes detected for rack " + rack.getRackNo() +
                    ": " + changes.toString());

            // Write the FULL record with ALL current data
            writeRecord(BAbsTime.now());

            LOGGER.info("✅ History record written for rack " + rack.getRackNo());
        } else {
            LOGGER.fine("No changes detected for rack " + rack.getRackNo());
        }
    }

    public abstract boolean isHistoryIdUnique(String proposedHistoryId);

    /**
     * Called when parent rack properties change
     */
    public void onRackChanged(BDcRack rack) {
        if (!getEnabled() || !isRunning()) {
            return;
        }

        LOGGER.fine("Rack change detected: " + rack.getRackNo());

        try {
            monitorAndWrite();
        } catch (IOException e) {
            LOGGER.severe("Error in monitorAndWrite: " + e.getMessage());
            setFault(e);
        }
    }

    /**
     * Write initial record with current rack values
     */
    @Override
    public void doWriteInitialRecord() {
        try {
            if (!getEnabled()) {
                LOGGER.info("History not enabled, skipping initial record");
                return;
            }

            if (!initHistorySuccessful) {
                LOGGER.warning("History not initialized, cannot write initial record");
                return;
            }

            BDcRack parent = getParentDcRack();
            if (parent == null) {
                LOGGER.warning("Parent DC Rack not found, cannot write initial record");
                return;
            }

            LOGGER.info("Writing initial history record for rack: " + parent.getRackNo());

            // Set start flag to true for initial record
            setStart(true);

            // Write record with current timestamp
            BAbsTime now = BAbsTime.now();
            writeRecord(now);

            // Update all last values after writing initial record
            updateLastValuesFromRack(parent);

            // Mark initial record as written
            setInitialRecordWritten(true);

            LOGGER.info("✅ Initial history record written successfully for rack: " + parent.getRackNo());

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to write initial history record", e);
            setFault(e);
        }
    }

    /**
     * Update all last values from the current rack state
     */
    private void updateLastValuesFromRack(BDcRack rack) {
        setLastDcName(rack.getDcName());
        setLastServerHall(rack.getServerHall());
        setLastRow(rack.getRow());
        setLastRackNo(rack.getRackNo());
        setLastApplicationName(rack.getApplicationName());
        setLastAoName(rack.getAoName());
        setLastRatedPower(rack.getRatedPower());
    }

    /**
     * Initialize with current values from rack
     */
    @Override
    public void started() throws Exception {
        super.started();

        LOGGER.info("BDcRackCovHistoryExt started");

        BDcRack rack = getParentDcRack();
        if (rack != null) {
            LOGGER.info("Parent rack: " + rack.getRackNo());

            // Initialize ALL last values from current rack state
            updateLastValuesFromRack(rack);

            LOGGER.info("Initialized with all rack data");
        } else {
            LOGGER.warning("No parent rack found at startup");
        }
    }

    /**
     * Debug method to check extension state
     */
    public void debugState() {
        LOGGER.info("=== BDcRackCovHistoryExt DEBUG ===");
        LOGGER.info("Enabled: " + getEnabled());
        LOGGER.info("Active: " + getActive());
        LOGGER.info("Initialized: " + initHistorySuccessful);
        LOGGER.info("Deadband: " + getDeadband());
        LOGGER.info("Initial Record Written: " + getInitialRecordWritten());

        LOGGER.info("\n--- Last Stored Values (Hidden) ---");
        LOGGER.info("Last DC Name: " + getLastDcName());
        LOGGER.info("Last Server Hall: " + getLastServerHall());
        LOGGER.info("Last Row: " + getLastRow());
        LOGGER.info("Last Rack No: " + getLastRackNo());
        LOGGER.info("Last Application: " + getLastApplicationName());
        LOGGER.info("Last AO Name: " + getLastAoName());
        LOGGER.info("Last Rated Power: " + getLastRatedPower());

        BDcRack rack = getParentDcRack();
        if (rack != null) {
            LOGGER.info("\n--- Current Rack Values ---");
            LOGGER.info("Current DC Name: " + rack.getDcName());
            LOGGER.info("Current Server Hall: " + rack.getServerHall());
            LOGGER.info("Current Row: " + rack.getRow());
            LOGGER.info("Current Rack No: " + rack.getRackNo());
            LOGGER.info("Current Application: " + rack.getApplicationName());
            LOGGER.info("Current AO Name: " + rack.getAoName());
            LOGGER.info("Current Rated Power: " + rack.getRatedPower());
        } else {
            LOGGER.info("Parent Rack: null");
        }

        // Show last record if available - with proper type checking
        BHistoryRecord lastRec = getLastRecord();
        if (lastRec != null) {
            LOGGER.info("\n--- Last Record ---");
            LOGGER.info("Timestamp: " + lastRec.getTimestamp());
            if (lastRec instanceof BStringTrendRecord) {
                LOGGER.info("Value: " + ((BStringTrendRecord)lastRec).getValue());
            } else {
                LOGGER.info("Record type: " + lastRec.getClass().getName());
            }
        }

        LOGGER.info("================================");
    }
}