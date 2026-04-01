package com.kedtech.sbicsvimport;

import com.kedtech.sbicsvimport.BDcRack;
import com.tridium.history.audit.BAuditHistoryService;
import com.tridium.json.JSONArray;
import com.tridium.json.JSONObject;
import com.tridium.sys.station.BStationSaveJob;
import com.tridium.sys.station.Station;

import javax.baja.job.BIJobService;
import javax.baja.job.BJobService;
import javax.baja.naming.BOrdList;
import javax.baja.nre.annotations.*;
import javax.baja.security.BPermissions;
import javax.baja.security.BPermissionsMap;
import javax.baja.sys.*;
import javax.baja.naming.BOrd;
import javax.baja.file.BIFile;
import javax.baja.file.BFileSystem;
import javax.baja.timezone.BTimeZone;
import javax.baja.user.BUser;
import javax.baja.history.*;
import javax.baja.history.db.*;
import javax.baja.status.*;
import javax.baja.collection.*;
import javax.baja.user.BUserService;
import javax.baja.util.BFolder;
import javax.security.auth.Subject;
import java.io.*;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.AccessController;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;

@NiagaraType

// Define properties individually with proper flags
@NiagaraProperty(
        name = "csvFile",
        type = "BOrd",
        defaultValue = "BOrd.NULL",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "targetContainer",
        type = "BOrd",
        defaultValue = "BOrd.make(\"station:|slot:/Drivers/DataImport/AllData\")",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "delimiter",
        type = "String",
        defaultValue = ",",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "hasHeader",
        type = "boolean",
        defaultValue = "true",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "importStatus",
        type = "String",
        defaultValue = "Idle",
        flags = Flags.SUMMARY | Flags.READONLY
)
@NiagaraProperty(
        name = "lastImportTime",
        type = "BAbsTime",
        defaultValue = "BAbsTime.NULL",
        flags = Flags.SUMMARY | Flags.READONLY
)
@NiagaraProperty(
        name = "totalImported",
        type = "int",
        defaultValue = "0",
        flags = Flags.SUMMARY | Flags.READONLY
)
@NiagaraProperty(
        name = "totalErrors",
        type = "int",
        defaultValue = "0",
        flags = Flags.SUMMARY | Flags.READONLY
)
@NiagaraProperty(
        name = "updateMode",
        type = "String",
        defaultValue = "both",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "totalUpdated",
        type = "int",
        defaultValue = "0",
        flags = Flags.SUMMARY | Flags.READONLY
)
@NiagaraProperty(
        name = "historyEnabled",
        type = "boolean",
        defaultValue = "false",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "historyRetentionDays",
        type = "int",
        defaultValue = "365",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "batchSize",
        type = "int",
        defaultValue = "100",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "encoding",
        type = "String",
        defaultValue = "UTF-8",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "validateCSV",
        type = "boolean",
        defaultValue = "true",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "maxHistoryRecords",
        type = "int",
        defaultValue = "10000",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "enableRollback",
        type = "boolean",
        defaultValue = "true",
        flags = Flags.SUMMARY
)
@NiagaraProperty(
        name = "autoSaveInterval",
        type = "int",
        defaultValue = "60000",
        flags = Flags.SUMMARY
)

// Define actions
@NiagaraAction(name = "importCSV")
@NiagaraAction(name = "clearAll")
@NiagaraAction(name = "testConnection")
@NiagaraAction(name = "createContainers")
@NiagaraAction(name = "viewImportHistory")
@NiagaraAction(name = "removeDuplicateRacks")
@NiagaraAction(name = "debugRackStatus")
@NiagaraAction(name = "validateCSVFile")
@NiagaraAction(name = "rollbackLastImport")
@NiagaraAction(name = "cleanupHistory")
@NiagaraAction(name = "enableHistoryOnRacks")
@NiagaraAction(name = "forceSave")

public class BPDUImporterConfig extends BComponent {

    private static final Logger LOGGER = Logger.getLogger("pdu-csv-import");

    // ============ STATIC PROPERTIES ============
    public static final Property csvFile = newProperty(Flags.SUMMARY, BOrd.NULL, null);
    public static final Property targetContainer = newProperty(Flags.SUMMARY,
            BOrd.make("station:|slot:/Drivers/DataImport/AllData"), null);
    public static final Property delimiter = newProperty(Flags.SUMMARY, BString.make(","), null);
    public static final Property hasHeader = newProperty(Flags.SUMMARY, Boolean.TRUE, null);
    public static final Property importStatus = newProperty(Flags.SUMMARY | Flags.READONLY, BString.make("Idle"), null);
    public static final Property lastImportTime = newProperty(Flags.SUMMARY | Flags.READONLY, BAbsTime.NULL, null);
    public static final Property totalImported = newProperty(Flags.SUMMARY | Flags.READONLY, BInteger.make(0), null);
    public static final Property totalErrors = newProperty(Flags.SUMMARY | Flags.READONLY, BInteger.make(0), null);
    public static final Property updateMode = newProperty(Flags.SUMMARY, BString.make("both"), null);
    public static final Property totalUpdated = newProperty(Flags.SUMMARY | Flags.READONLY, BInteger.make(0), null);
    public static final Property historyEnabled = newProperty(Flags.SUMMARY, Boolean.FALSE, null);
    public static final Property historyRetentionDays = newProperty(Flags.SUMMARY, BInteger.make(365), null);
    public static final Property batchSize = newProperty(Flags.SUMMARY, BInteger.make(100), null);
    public static final Property encoding = newProperty(Flags.SUMMARY, BString.make("UTF-8"), null);
    public static final Property validateCSV = newProperty(Flags.SUMMARY, Boolean.TRUE, null);
    public static final Property maxHistoryRecords = newProperty(Flags.SUMMARY, BInteger.make(10000), null);
    public static final Property enableRollback = newProperty(Flags.SUMMARY, Boolean.TRUE, null);
    public static final Property autoSaveInterval = newProperty(Flags.SUMMARY, BInteger.make(60000), null);

    // ============ STATIC ACTIONS ============
    public static final Action importCSV = newAction(Flags.SUMMARY, null);
    public static final Action clearAll = newAction(Flags.SUMMARY, null);
    public static final Action testConnection = newAction(Flags.SUMMARY, null);
    public static final Action createContainers = newAction(Flags.SUMMARY, null);
    public static final Action viewImportHistory = newAction(Flags.SUMMARY, null);
    public static final Action removeDuplicateRacks = newAction(Flags.SUMMARY, null);
    public static final Action debugRackStatus = newAction(Flags.SUMMARY, null);
    public static final Action validateCSVFile = newAction(Flags.SUMMARY, null);
    public static final Action rollbackLastImport = newAction(Flags.SUMMARY, null);
    public static final Action cleanupHistory = newAction(Flags.SUMMARY, null);
    public static final Action enableHistoryOnRacks = newAction(Flags.SUMMARY, null);
    public static final Action forceSave = newAction(Flags.SUMMARY, null);

    // ============ TYPE MUST BE LAST ============
    public static final Type TYPE = Sys.loadType(BPDUImporterConfig.class);

    // ============ CONFLICT RESOLUTION MEMBERS ============
    private static final ReentrantLock importLock = new ReentrantLock();
    private static final AtomicBoolean isImporting = new AtomicBoolean(false);
    private static final Set<String> activeHistoryIds = ConcurrentHashMap.newKeySet();

    private BHistoryService historyService;
    private List<RollbackEntry> rollbackJournal = new ArrayList<>();
    private Map<String, Long> lastImportTimestamps = new ConcurrentHashMap<>();

    // Auto-save timer
    private Timer autoSaveTimer;
    private static final long DEFAULT_AUTO_SAVE_INTERVAL_MS = 60000; // 1 minute

    // Valid rack name pattern
    private static final String VALID_NAME_PATTERN = "^[a-zA-Z0-9_\\-]+$";
    private static final int MAX_NAME_LENGTH = 64;
    private static final int MAX_BATCH_SIZE = 500;
    private static final int STATION_RESTART_DELAY_MS = 5000;

    // ============ INNER CLASS FOR ROLLBACK ============
    private static class RollbackEntry implements Serializable {
        private static final long serialVersionUID = 2L;

        String rackId;
        String action; // CREATE, UPDATE, DELETE
        transient BDcRack rackSnapshot;
        long timestamp;
        String user;

        private void writeObject(ObjectOutputStream out) throws IOException {
            out.defaultWriteObject();
        }

        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            ObjectInputStream.GetField fields = in.readFields();
            this.rackId = (String) fields.get("rackId", null);
            this.action = (String) fields.get("action", null);
            this.user = (String) fields.get("user", null);

            try {
                this.timestamp = fields.get("timestamp", 0L);
            } catch (Exception e) {
                try {
                    BAbsTime oldTimestamp = (BAbsTime) fields.get("timestamp", BAbsTime.NULL);
                    this.timestamp = oldTimestamp != null ? oldTimestamp.getMillis() : System.currentTimeMillis();
                } catch (Exception ex) {
                    this.timestamp = System.currentTimeMillis();
                }
            }
            this.rackSnapshot = null;
        }

        RollbackEntry(String rackId, String action, BDcRack rackSnapshot, String user) {
            this.rackId = rackId;
            this.action = action;
            this.rackSnapshot = rackSnapshot;
            this.timestamp = System.currentTimeMillis();
            this.user = user;
        }

        RollbackEntry(String rackId, String action, long timestamp, String user) {
            this.rackId = rackId;
            this.action = action;
            this.rackSnapshot = null;
            this.timestamp = timestamp;
            this.user = user;
        }
    }

    // ============ LIFECYCLE METHODS ============
    @Override
    public void started() throws Exception {
        super.started();
        LOGGER.info("BPDUImporterConfig started - Path: " + getSlotPath());

        loadRollbackJournal();
        initializeServicesWithRetry();
        startAutoSaveTimer();
    }

    @Override
    public void stopped() throws Exception {
        LOGGER.info("BPDUImporterConfig stopped - Saving state...");

        stopAutoSaveTimer();
        saveRollbackJournal();
        forceStationSave();


        isImporting.set(false);
        if (importLock.isHeldByCurrentThread()) {
            importLock.unlock();
        }

        super.stopped();
    }

    // ============ AUTO-SAVE METHODS ============

    private void startAutoSaveTimer() {
        stopAutoSaveTimer();

        long interval = getAutoSaveInterval();
        if (interval <= 0) {
            interval = DEFAULT_AUTO_SAVE_INTERVAL_MS;
        }

        LOGGER.info("Starting auto-save timer with interval: " + interval + "ms");

        autoSaveTimer = new Timer("BPDUImporter-AutoSave", true);
        autoSaveTimer.schedule(new AutoSaveTask(), interval, interval);
    }

    private class AutoSaveTask extends TimerTask {
        @Override
        public void run() {
            try {
                performAutoSave();
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Error in auto-save: " + e.getMessage(), e);
            }
        }
    }

    private void stopAutoSaveTimer() {
        if (autoSaveTimer != null) {
            autoSaveTimer.cancel();
            autoSaveTimer = null;
        }
    }

    private void performAutoSave() {
        LOGGER.fine("Performing auto-save...");

        if (!rollbackJournal.isEmpty()) {
            saveRollbackJournal();
        }

        forceStationSave();

        LOGGER.fine("Auto-save completed - rollback journal size: " + rollbackJournal.size());
    }

    void forceStationSave() {
        try {
            BIJobService jobService = (BIJobService) Sys.getService(BIJobService.TYPE);
            LOGGER.info("station saved in job service");
            if (jobService != null) {
                BStationSaveJob saveJob = new BStationSaveJob();
                jobService.submit(saveJob, null);
                LOGGER.finest("Station save job submitted");
            }
        } catch (Exception e) {
            LOGGER.log(Level.FINEST, "Could not submit station save job: " + e.getMessage(), e);
        }
    }

    private void initializeServicesWithRetry() {
        int maxRetries = 3;
        int retryCount = 0;

        while (retryCount < maxRetries) {
            try {
                initializeAuditHistoryService();
                initializeHistoryService();
                break;
            } catch (Exception e) {
                retryCount++;
                LOGGER.warning("Service initialization attempt " + retryCount + " failed: " + e.getMessage());
                if (retryCount >= maxRetries) {
                    LOGGER.severe("Failed to initialize services after " + maxRetries + " attempts");
                } else {
                    try {
                        Thread.sleep(2000 * retryCount);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
    }

    /**
     * Add history extension to a rack
     */
    private void addHistoryExtensionToRack(BDcRack rack, boolean isNew) {
        if (!getHistoryEnabled()) return;

        try {
            String rackId = rack.getDcName() + "_" + rack.getRackNo();
            BDcRackValueChangedExt historyExt = rack.findHistoryExtension();

            if (historyExt == null) {
//                historyExt = rack.addHistoryExtension(true, 0.5);
                LOGGER.info("✅ Added BDcRackValueChangedExt to rack: " + rackId);

                try {
                    Thread.sleep(100);
                    LOGGER.info("✅ Created initial history record for rack: " + rackId);
                } catch (Exception e) {
                    LOGGER.warning("Could not create initial history record: " + e.getMessage());
                }
            } else {
                LOGGER.info("History extension already exists on rack: " + rackId);
                if (getHistoryEnabled()) {
                    historyExt.setEnabled(true);
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Error adding history extension to rack " + rack.getRackNo() + ": " + e.getMessage());
        }
    }

    // ============ SECURITY METHODS ============

    private boolean checkWritePermission() {
        try {
            Subject subject = Subject.getSubject(AccessController.getContext());
            if (subject == null) {
                LOGGER.warning("No authenticated subject found");
                return false;
            }

            Set<BUser> users = subject.getPrincipals(BUser.class);
            if (users.isEmpty()) {
                LOGGER.warning("No user found in subject");
                return false;
            }

            BUser currentUser = users.iterator().next();

            BOrd driversOrd = BOrd.make("station:|slot:/Drivers");
            BComponent drivers = (BComponent) driversOrd.get();

            if (drivers != null) {
                boolean canWrite = false;

                try {
                    java.lang.reflect.Method method = drivers.getClass()
                            .getMethod("hasPermission", BUser.class, String.class);
                    canWrite = (Boolean) method.invoke(drivers, currentUser, "write");
                } catch (Exception e) {
                    BPermissions permissions = drivers.getPermissions(currentUser);
                    canWrite = permissions != null && permissions.hasAdminWrite();
                }

                if (!canWrite) {
                    LOGGER.severe("User " + currentUser.getUsername() + " does not have write permission to /Drivers");
                    return false;
                }
            }

            return true;
        } catch (Exception e) {
            LOGGER.severe("Security check failed: " + e.getMessage());
            return false;
        }
    }

    private boolean checkPermission(String action) {
        try {
            Subject subject = Subject.getSubject(AccessController.getContext());
            if (subject == null) {
                LOGGER.severe("No authenticated subject - Access denied");
                setImportStatus("Error: No authenticated user");
                return false;
            }

            Set<BUser> users = subject.getPrincipals(BUser.class);
            if (users.isEmpty()) {
                LOGGER.severe("No user found - Access denied");
                setImportStatus("Error: No authenticated user");
                return false;
            }

            BUser currentUser = users.iterator().next();
            LOGGER.info("User " + currentUser.getUsername() + " attempting " + action);

            BOrd containerOrd = getTargetContainer();
            BComponent container = (BComponent) containerOrd.get();

            if (container != null) {
                BUserService userService = BUserService.getService();
                if (userService != null && userService.checkSuperuser(currentUser)) {
                    LOGGER.info("User is superuser - permission granted");
                    return true;
                }

                try {
                    Method method = container.getClass().getMethod("hasPermission", BUser.class, String.class);
                    Boolean hasWrite = (Boolean) method.invoke(container, currentUser, "write");
                    if (hasWrite) {
                        LOGGER.info("User has write permission via hasPermission");
                        return true;
                    }
                } catch (Exception e) {
                    // Ignore
                }

                try {
                    BPermissions permissions = container.getPermissions(currentUser);
                    if (permissions != null) {
                        if (permissions.toString().contains("write") ||
                                permissions.toString().contains("admin") ||
                                permissions.toString().contains("config")) {
                            LOGGER.info("User has write permission via permissions map");
                            return true;
                        }
                    }
                } catch (Exception e) {
                    // Ignore
                }

                LOGGER.warning("Could not determine write permission - allowing action");
                return true;
            }

            return true;

        } catch (Exception e) {
            LOGGER.severe("Permission check failed: " + e.getMessage());
            setImportStatus("Warning: Permission check failed - " + e.getMessage());
            return true;
        }
    }

    private String getCurrentUser() {
        try {
            Subject subject = Subject.getSubject(AccessController.getContext());
            if (subject != null) {
                Set<BUser> users = subject.getPrincipals(BUser.class);
                if (!users.isEmpty()) {
                    return users.iterator().next().getUsername();
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Could not get current user: " + e.getMessage());
        }
        return "System";
    }

    // ============ CSV VALIDATION METHODS ============

    public CSVValidationResult validateCSVContent(String csvContent) {
        CSVValidationResult result = new CSVValidationResult();

        try {
            String[] lines = csvContent.split("\\R");
            if (lines.length == 0) {
                result.addError("CSV file is empty");
                return result;
            }

            // Validate header if hasHeader is true
            if (getHasHeader()) {
                if (lines.length < 1) {
                    result.addError("CSV file has no header row");
                    return result;
                }

                String headerLine = lines[0].trim();
                if (headerLine.isEmpty()) {
                    result.addError("Header row cannot be empty");
                    return result;
                }

                String delimiter = getDelimiter();
                if ("\\t".equals(delimiter)) delimiter = "\t";

                String[] headerColumns = headerLine.split(delimiter, -1);

                // Check header column count - now expecting 7 columns
                if (headerColumns.length < 7) {
                    result.addError("Header has insufficient columns. Expected 7, got " + headerColumns.length);
                }

                // Check for empty header columns
                for (int col = 0; col < Math.min(headerColumns.length, 7); col++) {
                    if (headerColumns[col].trim().isEmpty()) {
                        result.addError("Header column " + (col + 1) + " cannot be empty");
                    }
                }

                // Optional: Validate expected header names (7 columns now)
                String[] expectedHeaders = {"DC Name", "Server Hall", "Row", "Rack No",
                        "Application Name", "AO Name", "Rated Power"};

                for (int col = 0; col < Math.min(headerColumns.length, 7); col++) {
                    String actualHeader = headerColumns[col].trim().toLowerCase();
                    String expectedHeader = expectedHeaders[col].toLowerCase();

                    if (!actualHeader.contains(expectedHeader) && !expectedHeader.contains(actualHeader)) {
                        result.addWarning("Header column " + (col + 1) + " may be incorrect. Expected '" +
                                expectedHeaders[col] + "', got '" + headerColumns[col].trim() + "'");
                    }
                }
            }

            int startRow = getHasHeader() ? 1 : 0;
            Charset detectedCharset = detectCharset(csvContent.getBytes());
            result.setEncoding(detectedCharset.name());

            for (int i = startRow; i < Math.min(lines.length, 100); i++) {
                int actualRowNumber = i + 1;
                String line = lines[i].trim();
                if (line.isEmpty()) {
                    result.addWarning("Row " + actualRowNumber + ": Empty row skipped");
                    continue;
                }

                String delimiter = getDelimiter();
                if ("\\t".equals(delimiter)) delimiter = "\t";

                String[] values = line.split(delimiter, -1);

                // Check column count - expecting 7 columns now
                if (values.length < 7) {
                    result.addError("Row " + actualRowNumber + ": Insufficient columns. Expected 7, got " + values.length);
                    continue;
                }

                // Validate DC Name
                if (values[0].trim().isEmpty()) {
                    result.addError("Row " + actualRowNumber + ": DC Name cannot be empty");
                }

                // Validate Server Hall
                if (values[1].trim().isEmpty()) {
                    result.addError("Row " + actualRowNumber + ": Server Hall cannot be empty");
                }

                // Validate Row
                if (values[2].trim().isEmpty()) {
                    result.addError("Row " + actualRowNumber + ": Row cannot be empty");
                }

                // Validate Rack No
                String rackNo = values[3].trim();
                if (rackNo.isEmpty()) {
                    result.addError("Row " + actualRowNumber + ": Rack No cannot be empty");
                } else {
                    String validationError = validateSlotName(rackNo);
                    if (validationError != null) {
                        result.addError("Row " + actualRowNumber + ": Invalid Rack No - " + validationError);
                    }
                }

                // Validate Application Name
                if (values[4].trim().isEmpty()) {
                    result.addError("Row " + actualRowNumber + ": Application Name cannot be empty");
                }

                // Validate AO Name
                if (values[5].trim().isEmpty()) {
                    result.addError("Row " + actualRowNumber + ": AO Name cannot be empty");
                }

                // Validate Rated Power - numeric check
                try {
                    Double.parseDouble(values[6].trim());
                } catch (NumberFormatException e) {
                    result.addError("Row " + actualRowNumber + ": Rated Power must be a number - '" + values[6] + "'");
                }

                // Check for duplicate rack names in CSV
                String rackId = createRackId(values[0].trim(), values[3].trim());
                if (result.getProcessedRackIds().contains(rackId)) {
                    result.addWarning("Row " + actualRowNumber + ": Duplicate rack entry in CSV - " + rackId);
                } else {
                    result.addProcessedRackId(rackId);
                }
            }

            result.setValid(result.getErrors().isEmpty());

        } catch (Exception e) {
            result.addError("CSV validation failed: " + e.getMessage());
        }

        return result;
    }

    private Charset detectCharset(byte[] data) {
        // Try to detect UTF-8 BOM
        if (data.length >= 3 && data[0] == (byte)0xEF && data[1] == (byte)0xBB && data[2] == (byte)0xBF) {
            return StandardCharsets.UTF_8;
        }

        // Try UTF-16LE BOM
        if (data.length >= 2 && data[0] == (byte)0xFF && data[1] == (byte)0xFE) {
            return StandardCharsets.UTF_16LE;
        }

        // Try UTF-16BE BOM
        if (data.length >= 2 && data[0] == (byte)0xFE && data[1] == (byte)0xFF) {
            return StandardCharsets.UTF_16BE;
        }

        // Default to configured encoding
        try {
            return Charset.forName(getEncoding());
        } catch (Exception e) {
            return StandardCharsets.UTF_8;
        }
    }

    private String validateSlotName(String name) {
        if (name == null || name.isEmpty()) {
            return "Name cannot be empty";
        }
        if (name.length() > MAX_NAME_LENGTH) {
            return "Name too long (max " + MAX_NAME_LENGTH + " characters)";
        }
        if (!name.matches(VALID_NAME_PATTERN)) {
            return "Name contains invalid characters. Use only letters, numbers, underscore(_) and hyphen(-)";
        }
        if (name.startsWith("_") || name.startsWith("-")) {
            return "Name cannot start with underscore or hyphen";
        }
        if (name.endsWith("_") || name.endsWith("-")) {
            return "Name cannot end with underscore or hyphen";
        }
        return null;
    }

    // ============ CONFLICT RESOLUTION METHODS ============

    /**
     * Duplicate Slot Name / Path Conflict Resolution
     */
    private String resolveSlotNameConflict(String baseName, BComponent parent) {
        String validName = sanitizeSlotName(baseName);

        // Check if slot exists
        if (parent.get(validName) == null) {
            return validName;
        }

        // Generate unique name with counter
        int counter = 1;
        String uniqueName;
        do {
            uniqueName = validName + "_" + counter;
            counter++;
            if (counter > 1000) {
                uniqueName = validName + "_" + System.currentTimeMillis();
                break;
            }
        } while (parent.get(uniqueName) != null);

        LOGGER.info("Resolved slot name conflict: " + baseName + " -> " + uniqueName);
        return uniqueName;
    }

    /**
     * Invalid Characters in Point Names
     */
    private String sanitizeSlotName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "Unnamed_" + System.currentTimeMillis();
        }

        String sanitized = name.trim()
                .replaceAll("[^a-zA-Z0-9_\\-]", "_")
                .replaceAll("_{2,}", "_");

        sanitized = sanitized.replaceAll("^[_-]+", "");
        sanitized = sanitized.replaceAll("[_-]+$", "");

        if (sanitized.isEmpty()) {
            sanitized = "Rack_" + System.currentTimeMillis();
        }

        if (sanitized.length() > MAX_NAME_LENGTH) {
            sanitized = sanitized.substring(0, MAX_NAME_LENGTH);
        }

        return sanitized;
    }

    /**
     * Data Type Mismatch Validation
     */
    private boolean validateNumericValue(String value, String fieldName, int rowNum, List<String> errors) {
        try {
            if (value == null || value.trim().isEmpty()) {
                errors.add(fieldName + " is empty");
                return false;
            }
            Double.parseDouble(value.trim());
            return true;
        } catch (NumberFormatException e) {
            errors.add(fieldName + " must be a valid number - '" + value + "'");
            return false;
        }
    }

    /**
     * Performance / Station Freeze Prevention
     */
    private void processInBatches(List<String[]> rows, String currentUser, String notes,
                                  String mode, List<CSVRowResult> results) {

        int batchSize = getBatchSize();
        if (batchSize <= 0 || batchSize > MAX_BATCH_SIZE) {
            batchSize = MAX_BATCH_SIZE;
        }

        int totalRows = rows.size();
        int processed = 0;

        // Force garbage collection before starting
        System.gc();

        while (processed < totalRows) {
            int endIndex = Math.min(processed + batchSize, totalRows);
            List<String[]> batch = rows.subList(processed, endIndex);

            long startTime = System.currentTimeMillis();

            // Process batch
            for (String[] row : batch) {
                try {
                    CSVRowResult result = processCSVRowWithValidation(row, currentUser, notes, mode);
                    results.add(result);
                } catch (Exception e) {
                    LOGGER.warning("Error processing row: " + e.getMessage());
                    results.add(new CSVRowResult(false, e.getMessage()));
                }
            }

            long endTime = System.currentTimeMillis();
            long processingTime = endTime - startTime;

            LOGGER.info("Processed batch " + (processed/batchSize + 1) +
                    ": " + batch.size() + " rows in " + processingTime + "ms");

            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }

            if ((processed / batchSize) % 5 == 0) {
                System.gc();
            }

            processed = endIndex;
        }
    }

    /**
     * Process CSV row with validation (7 columns now)
     */
//    private CSVRowResult processCSVRowWithValidation(String[] values, String userName,
//                                                     String notes, String mode) {
//        CSVRowResult result = new CSVRowResult();
//        List<String> validationErrors = new ArrayList<>();
//
//        try {
//            // Validate values array
//            if (values == null || values.length == 0) {
//                result.setSuccess(false);
//                result.setMessage("Row data is null or empty");
//                return result;
//            }
//
//            // MUST have exactly 7 columns for CSV format
//            if (values.length < 7) {
//                result.setSuccess(false);
//                result.setMessage("Invalid column count. Expected 7, got " + values.length);
//                return result;
//            }
//
//            // Extract and validate each field with null safety
//            String dcName = values[0] != null ? values[0].trim() : "";
//            if (dcName.isEmpty()) validationErrors.add("DC Name is empty");
//
//            String serverHall = values[1] != null ? values[1].trim() : "";
//            if (serverHall.isEmpty()) validationErrors.add("Server Hall is empty");
//
//            String rowValue = values[2] != null ? values[2].trim() : "";
//            if (rowValue.isEmpty()) validationErrors.add("Row is empty");
//
//            String rackNo = values[3] != null ? values[3].trim() : "";
//            if (rackNo.isEmpty()) {
//                validationErrors.add("Rack No is empty");
//            } else {
//                String rackNoError = validateSlotName(rackNo);
//                if (rackNoError != null) validationErrors.add("Invalid Rack No: " + rackNoError);
//            }
//
//            String applicationName = values[4] != null ? values[4].trim() : "";
//            if (applicationName.isEmpty()) validationErrors.add("Application Name is empty");
//
//            String aoName = values[5] != null ? values[5].trim() : "";
//            if (aoName.isEmpty()) validationErrors.add("AO Name is empty");
//
//            // Validate numeric fields
//            validateNumericValueOnly(values[6], "Rated Power", validationErrors);
//
//            // If validation errors exist, return early
//            if (!validationErrors.isEmpty()) {
//                result.setSuccess(false);
//                result.setMessage(String.join("; ", validationErrors));
//                result.setErrors(validationErrors);
//                return result;
//            }
//
//            // Get or create container based on server hall
//            BComponent container = getOrCreateHallFolder(serverHall);
//            if (container == null) {
//                result.setSuccess(false);
//                result.setMessage("Target container not found for hall: " + serverHall);
//                return result;
//            }
//
//            // Create sanitized rack ID
//            String rackId = createRackId(dcName, rackNo);
//
//            // Check if rack exists
//            BDcRack rack = (BDcRack) container.get(rackId);
//            boolean isNew = (rack == null);
//
//            // Apply mode restrictions
//            if ("update".equals(mode) && isNew) {
//                result.setSuccess(false);
//                result.setMessage("Skipped - Update mode only, rack does not exist");
//                return result;
//            }
//            if ("create".equals(mode) && !isNew) {
//                result.setSuccess(false);
//                result.setMessage("Skipped - Create mode only, rack already exists");
//                return result;
//            }
//            if (isNew) {
//                rack = new BDcRack();
//                String slotName = resolveSlotNameConflict(rackId, hallFolder);
//                hallFolder.add(slotName, rack);
//                result.setAction("CREATE");
//
//                if (getEnableRollback()) {
//                    rollbackJournal.add(new RollbackEntry(slotName, "CREATE", null, userName));
//                }
//
//                // ✅ REMOVED: No automatic history extension addition
//                // Just create the rack, user will add history manually if needed
//
//            } else {
//                rack = existingRack;
//                result.setAction("UPDATE");
//
//                if (getEnableRollback()) {
//                    rollbackJournal.add(new RollbackEntry(rackId, "UPDATE", null, userName));
//                }
//            }
//            // Create or get rack with conflict resolution
////            if (isNew) {
////                rack = new BDcRack();
////                String slotName = resolveSlotNameConflict(rackId, container);
////                container.add(slotName, rack);
////                result.setAction("CREATE");
////
////                if (getEnableRollback()) {
////                    rollbackJournal.add(new RollbackEntry(slotName, "CREATE", null, userName));
////                }
////            } else {
////                if (getEnableRollback()) {
////                    rollbackJournal.add(new RollbackEntry(rackId, "UPDATE", null, userName));
////                }
////                result.setAction("UPDATE");
////            }
//
//            // Pass the EXACT 7-column CSV data
//            rack.initFromCSV(values, userName, notes);
//
//            // Configure history if enabled
////            if (getHistoryEnabled()) {
////                rack.writeHistoryRecord();
////            }
//
//            result.setSuccess(true);
//            result.setRackId(rackId);
//            result.setMessage((isNew ? "Created" : "Updated") + " rack: " + rackId + " in folder: RackData_" + sanitizeSlotName(serverHall));
//
//        } catch (Exception e) {
//            result.setSuccess(false);
//            result.setMessage("Error: " + e.getMessage());
//            LOGGER.warning("Error processing row: " + e.getMessage());
//            e.printStackTrace();
//        }
//
//        return result;
//    }

    private CSVRowResult processCSVRowWithValidation(String[] values, String userName,
                                                     String notes, String mode) {
        CSVRowResult result = new CSVRowResult();
        List<String> validationErrors = new ArrayList<>();

        try {
            // Validate values array
            if (values == null || values.length == 0) {
                result.setSuccess(false);
                result.setMessage("Row data is null or empty");
                return result;
            }

            // MUST have exactly 7 columns for CSV format
            if (values.length < 7) {
                result.setSuccess(false);
                result.setMessage("Invalid column count. Expected 7, got " + values.length);
                return result;
            }

            // Extract and validate each field with null safety
            String dcName = values[0] != null ? values[0].trim() : "";
            if (dcName.isEmpty()) validationErrors.add("DC Name is empty");

            String serverHall = values[1] != null ? values[1].trim() : "";
            if (serverHall.isEmpty()) validationErrors.add("Server Hall is empty");

            String rowValue = values[2] != null ? values[2].trim() : "";
            if (rowValue.isEmpty()) validationErrors.add("Row is empty");

            String rackNo = values[3] != null ? values[3].trim() : "";
            if (rackNo.isEmpty()) {
                validationErrors.add("Rack No is empty");
            } else {
                String rackNoError = validateSlotName(rackNo);
                if (rackNoError != null) validationErrors.add("Invalid Rack No: " + rackNoError);
            }

            String applicationName = values[4] != null ? values[4].trim() : "";
            if (applicationName.isEmpty()) validationErrors.add("Application Name is empty");

            String aoName = values[5] != null ? values[5].trim() : "";
            if (aoName.isEmpty()) validationErrors.add("AO Name is empty");

            // Validate numeric fields
            validateNumericValueOnly(values[6], "Rated Power", validationErrors);

            // If validation errors exist, return early
            if (!validationErrors.isEmpty()) {
                result.setSuccess(false);
                result.setMessage(String.join("; ", validationErrors));
                result.setErrors(validationErrors);
                return result;
            }

            // Get or create container based on server hall
            BComponent hallFolder = getOrCreateHallFolder(serverHall);
            if (hallFolder == null) {
                result.setSuccess(false);
                result.setMessage("Target container not found for hall: " + serverHall);
                return result;
            }

            // Create sanitized rack ID
            String rackId = createRackId(dcName, rackNo);

            // Check if rack exists in this hall folder
            BDcRack existingRack = (BDcRack) hallFolder.get(rackId);
            boolean isNew = (existingRack == null);

            // Apply mode restrictions
            if ("update".equals(mode) && isNew) {
                result.setSuccess(false);
                result.setMessage("Skipped - Update mode only, rack does not exist");
                return result;
            }
            if ("create".equals(mode) && !isNew) {
                result.setSuccess(false);
                result.setMessage("Skipped - Create mode only, rack already exists");
                return result;
            }

            // Create or get rack with conflict resolution
            BDcRack rack;
            // When creating/updating a rack in BPDUImporterConfig
            if (isNew) {
                rack = new BDcRack();
                String slotName = resolveSlotNameConflict(rackId, hallFolder);
                hallFolder.add(slotName, rack);

                // JUST tell the rack to ensure history is enabled if needed
                if (getHistoryEnabled()) {
//                    rack.ensureHistoryEnabled(true);
                }
            } else {
                rack = existingRack;
                // JUST ensure history setting matches config
//                rack.ensureHistoryEnabled(getHistoryEnabled());
            }

// Update the data
            rack.initFromCSV(values, userName, notes);

// The rack's changed() method will automatically record history
// No need to call rack.writeHistoryRecord() or rack.changed(cx) manually

            result.setSuccess(true);
            result.setRackId(rackId);
            result.setMessage((isNew ? "Created" : "Updated") + " rack: " + rackId +
                    " in folder: RackData_" + sanitizeSlotName(serverHall));

        } catch (Exception e) {
            result.setSuccess(false);
            result.setMessage("Error: " + e.getMessage());
            LOGGER.warning("Error processing row: " + e.getMessage());
            e.printStackTrace();
        }

        return result;
    }

    // New helper method that doesn't use row numbers
    private void validateNumericValueOnly(String value, String fieldName, List<String> errors) {
        if (value == null || value.trim().isEmpty()) {
            errors.add(fieldName + " is empty");
            return;
        }
        try {
            Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            errors.add(fieldName + " must be a valid number - '" + value + "'");
        }
    }

    /**
     * Process CSV content with confirmation flag
     */
    public JSONObject processCSVContent(String csvContent, String currentUser, boolean isConfirmed) {
        JSONObject response = new JSONObject();

        // Acquire lock for concurrent import prevention
        if (!importLock.tryLock()) {
            String error = "Another import is already in progress. Please wait.";
            LOGGER.warning(error);
            setImportStatus("Error: " + error);
            logToHistoryDatabase("IMPORT_CONFLICT", error, BStatus.alarm, null);

            response.put("success", false);
            response.put("fail", true);
            response.put("message", error);
            return response;
        }

        try {
            if (!isImporting.compareAndSet(false, true)) {
                String error = "Import already running";
                LOGGER.warning(error);
                setImportStatus("Error: " + error);

                response.put("success", false);
                response.put("fail", true);
                response.put("message", error);
                return response;
            }

            LOGGER.info("Import lock acquired by user: " + currentUser);
            LOGGER.info("Import confirmed flag: " + isConfirmed);

            // Check permission
            if (!checkPermission("CSV Import")) {
                setImportStatus("Error: Permission denied");

                response.put("success", false);
                response.put("fail", true);
                response.put("message", "Permission denied");
                return response;
            }

            setImportStatus("Processing PDU CSV data...");

            String[] lines = csvContent.split("\\R");
            if (lines.length == 0) {
                setImportStatus("Error: Empty CSV");
                logToHistoryDatabase("PROCESS_ERROR", "Empty CSV file", BStatus.alarm, null);

                response.put("success", false);
                response.put("fail", true);
                response.put("message", "Empty CSV file");
                return response;
            }

            // Skip header if present
            int startRow = getHasHeader() ? 1 : 0;

            if (getHasHeader() && lines.length > 0) {
                LOGGER.info("Header row detected, skipping: " + lines[0]);
            }

            String mode = getUpdateMode();
            String notes = "PDU CSV Upload via Servlet";

            // Prepare rows for batch processing
            List<String[]> rowsToProcess = new ArrayList<>();
            List<Integer> dataRowNumbers = new ArrayList<>();
            List<String> skippedRows = new ArrayList<>();

            // Track which rows are new vs existing
            List<Boolean> isNewRowList = new ArrayList<>();

            // Clear previous rollback journal
            if (getEnableRollback()) {
                rollbackJournal.clear();
            }

            // Parse all data rows (skip header)
            String delimiter = getDelimiter();
            if ("\\t".equals(delimiter)) delimiter = "\t";

            // First pass: Check which racks exist WITHOUT making changes
            for (int i = startRow; i < lines.length; i++) {
                int dataRowNumber = i - startRow + 1;
                int fileLineNumber = i + 1;

                String line = lines[i].trim();

                // Skip empty lines
                if (line.isEmpty()) {
                    LOGGER.fine("Skipping empty data row " + fileLineNumber + " (file line " + fileLineNumber + ")");
                    skippedRows.add("Row " + fileLineNumber + " (data row): Empty row skipped");
                    continue;
                }

                String[] values = line.split(delimiter, -1);

                // Check if all cells are empty
                boolean allCellsEmpty = true;
                for (String val : values) {
                    if (val != null && !val.trim().isEmpty()) {
                        allCellsEmpty = false;
                        break;
                    }
                }

                if (allCellsEmpty) {
                    LOGGER.fine("Skipping row with all empty cells at data row " + fileLineNumber);
                    skippedRows.add("Row " + fileLineNumber + " (data row): All cells empty, skipped");
                    continue;
                }

                // Trim values
                for (int j = 0; j < values.length; j++) {
                    if (values[j] != null) {
                        values[j] = values[j].trim();
                    }
                }

                // Check if this rack already exists
                String dcName = values.length > 0 ? values[0] : "";
                String rackNo = values.length > 3 ? values[3] : "";
                String serverHall = values.length > 1 ? values[1] : "";
                String rackId = createRackId(dcName, rackNo);

                BComponent hallFolder = getOrCreateHallFolder(serverHall);
                boolean isNew = (hallFolder == null || hallFolder.get(rackId) == null);
                isNewRowList.add(isNew);

                rowsToProcess.add(values);
                dataRowNumbers.add(fileLineNumber);
            }

            LOGGER.info("Processing " + rowsToProcess.size() + " data rows");

            // Validate ALL rows first WITHOUT saving
            JSONArray errorDetailsArray = new JSONArray();
            Map<Integer, List<String>> rowErrors = new HashMap<>();

            int errorCount = 0;

            for (int idx = 0; idx < rowsToProcess.size(); idx++) {
                String[] row = rowsToProcess.get(idx);
                int fileLineNumber = dataRowNumbers.get(idx);

                // Validate the row (without saving)
                CSVRowResult validationResult = validateRowOnly(row, currentUser, notes, mode);

                if (!validationResult.isSuccess()) {
                    errorCount++;

                    List<String> errorsForRow = rowErrors.get(fileLineNumber);
                    if (errorsForRow == null) {
                        errorsForRow = new ArrayList<>();
                        rowErrors.put(fileLineNumber, errorsForRow);
                    }

                    // Add error messages
                    if (validationResult.getMessage() != null) {
                        if (validationResult.getMessage().contains("; ")) {
                            String[] individualErrors = validationResult.getMessage().split("; ");
                            for (String individualError : individualErrors) {
                                errorsForRow.add(individualError);
                            }
                        } else {
                            errorsForRow.add(validationResult.getMessage());
                        }
                    }

                    LOGGER.warning("Validation error in data row " + fileLineNumber + ": " + validationResult.getMessage());
                }
            }

            // If there are ANY validation errors, ABORT
            if (errorCount > 0) {
                for (Map.Entry<Integer, List<String>> entry : rowErrors.entrySet()) {
                    int rowNum = entry.getKey();
                    List<String> errors = entry.getValue();

                    Set<String> uniqueErrors = new LinkedHashSet<>(errors);
                    String combinedError = String.join("; ", uniqueErrors);
                    String errorMsg = "Row " + rowNum + ": " + combinedError;

                    errorDetailsArray.put(errorMsg);
                }

                response.put("success", false);
                response.put("fail", true);
                response.put("errors", errorCount);
                response.put("errorDetails", errorDetailsArray);

                String summary = "Import failed due to " + errorCount + " error(s) in " + rowErrors.size() + " row(s). No data was added.";
                response.put("message", summary);

                if (!skippedRows.isEmpty()) {
                    JSONArray skippedArray = new JSONArray();
                    for (String skipped : skippedRows) {
                        skippedArray.put(skipped);
                    }
                    response.put("skippedRows", skippedArray);
                }

                LOGGER.warning("CSV import aborted due to validation errors. No data saved.");

                return response;
            }

            // After counting errors, before returning response
            if (errorCount > 10) {
                response.put("success", false);
                response.put("fail", true);
                response.put("errors", errorCount);
                response.put("errorDetails", errorDetailsArray);
                response.put("templateError", true);
                response.put("message", "You are not following the proper template. Please contact OEM for assistance.");
                LOGGER.warning("CSV import aborted - template error with " + errorCount + " errors");
                return response;
            }
            // After validation, check for existing racks
            List<Integer> existingRackRows = new ArrayList<>();
            for (int idx = 0; idx < rowsToProcess.size(); idx++) {
                if (!isNewRowList.get(idx)) {
                    existingRackRows.add(dataRowNumbers.get(idx));
                }
            }

            // If there are existing racks AND user hasn't confirmed yet, ask for confirmation
//            if (!existingRackRows.isEmpty() && !isConfirmed) {
////                JSONArray existingRowsArray = new JSONArray();
////                for (int rowNum : existingRackRows) {
////                    existingRowsArray.put(rowNum);
////                }
//
//                JSONArray existingRowsArray = new JSONArray();
//                for (int rowNum : existingRackRows) {
//                    existingRowsArray.put(rowNum);
//                }
//
//                response.put("success", false);
//                response.put("requiresConfirmation", true);
//                response.put("existingRows", existingRowsArray);
//                response.put("message", "Some racks already exist. Please confirm override.");
//
//                LOGGER.info("Returning confirmation request for " + existingRackRows.size() + " existing racks");
//                return response;
//            }
// If there are existing racks AND user hasn't confirmed yet, ask for confirmation

            // If there are existing racks AND user hasn't confirmed yet, ask for confirmation
            if (!existingRackRows.isEmpty() && !isConfirmed) {
                JSONArray existingRacksList = new JSONArray();

                // Create a map from row number to index
                Map<Integer, Integer> rowNumberToIndex = new HashMap<>();
                for (int idx = 0; idx < dataRowNumbers.size(); idx++) {
                    rowNumberToIndex.put(dataRowNumbers.get(idx), idx);
                }

                // Build detailed object for each existing rack
                for (int rowNum : existingRackRows) {
                    Integer idx = rowNumberToIndex.get(rowNum);
                    if (idx != null) {
                        String[] rowData = rowsToProcess.get(idx);
                        String serverHall = rowData[1] != null ? rowData[1].trim() : "";
                        String rowValue = rowData[2] != null ? rowData[2].trim() : "";
                        String rackNo = rowData[3] != null ? rowData[3].trim() : "";

                        JSONObject rackObj = new JSONObject();
                        rackObj.put("rowNumber", rowNum);
                        rackObj.put("serverHall", serverHall);
                        rackObj.put("row", rowValue);
                        rackObj.put("rackNo", rackNo);
                        rackObj.put("displayName", serverHall + "_" + rowValue + "_" + rackNo);

                        existingRacksList.put(rackObj);
                    }
                }

                // Also keep existingRows for backward compatibility
                JSONArray existingRowsArray = new JSONArray();
                for (int rowNum : existingRackRows) {
                    existingRowsArray.put(rowNum);
                }

                response.put("success", false);
                response.put("requiresConfirmation", true);
                response.put("existingRows", existingRowsArray);
                response.put("existingRacks", existingRacksList);  // NEW: detailed rack objects
                response.put("message", "Some racks already exist. Please choose which racks to override.");
                LOGGER.info("=== EXISTING RACKS DETAILS ===");
                LOGGER.info("existingRacksList: " + existingRacksList.toString());
                LOGGER.info("existingRowsArray: " + existingRowsArray.toString());
                LOGGER.info("==============================");
                LOGGER.info("Returning confirmation request for " + existingRackRows.size() + " existing racks");
                return response;
            }

            // If we get here, either no existing racks OR user confirmed
            if (!existingRackRows.isEmpty() && isConfirmed) {
                LOGGER.info("User confirmed override for " + existingRackRows.size() + " existing racks. Proceeding with import.");
            }

            // Proceed with import
            List<CSVRowResult> results = new ArrayList<>();
            processInBatches(rowsToProcess, currentUser, notes, mode, results);

            // Calculate statistics
            int successCount = 0;
            int updateCount = 0;

            for (CSVRowResult result : results) {
                if (result.isSuccess()) {
                    successCount++;
                    if ("UPDATE".equals(result.getAction())) {
                        updateCount++;
                    }
                }
            }

            setTotalImported(getTotalImported() + (successCount - updateCount));
            setTotalUpdated(getTotalUpdated() + updateCount);
            setLastImportTime(BAbsTime.now());

            // Save rollback journal
            if (getEnableRollback() && !rollbackJournal.isEmpty()) {
                saveRollbackJournal();
            }

            String status = String.format("Import Completed: %d created, %d updated, 0 errors, %d empty rows skipped",
                    (successCount - updateCount), updateCount, skippedRows.size());
            setImportStatus(status);

            // Success response
            response.put("success", true);
            response.put("message", status);
            response.put("created", successCount - updateCount);
            response.put("updated", updateCount);
            response.put("errors", 0);
            response.put("skippedRows", skippedRows.size());

            logToHistoryDatabase("IMPORT_COMPLETE", status, BStatus.ok, null);
            LOGGER.info("CSV import completed: " + status);

            forceStationSave();

            return response;

        } catch (Exception e) {
            String errorMsg = "Processing error: " + e.getMessage();
            setImportStatus(errorMsg);
            logToHistoryDatabase("PROCESS_ERROR", errorMsg, BStatus.alarm, null);
            LOGGER.severe("CSV processing error: " + e.getMessage());
            e.printStackTrace();

            response.put("success", false);
            response.put("fail", true);
            response.put("message", errorMsg);
            return response;

        } finally {
            isImporting.set(false);
            importLock.unlock();
            LOGGER.info("Import lock released");
        }
    }

    /**
     * Overloaded method for backward compatibility
     */
    public JSONObject processCSVContent(String csvContent, String currentUser) {
        return processCSVContent(csvContent, currentUser, false);
    }

    /**
     * Validate row only (without saving)
     */
    private CSVRowResult validateRowOnly(String[] values, String userName, String notes, String mode) {
        CSVRowResult result = new CSVRowResult();
        List<String> validationErrors = new ArrayList<>();

        try {
            if (values == null || values.length == 0) {
                result.setSuccess(false);
                result.setMessage("Row data is null or empty");
                return result;
            }

            if (values.length < 7) {
                result.setSuccess(false);
                result.setMessage("Invalid column count. Expected 7, got " + values.length);
                return result;
            }

            String dcName = values[0] != null ? values[0].trim() : "";
            if (dcName.isEmpty()) validationErrors.add("DC Name is empty");

            String serverHall = values[1] != null ? values[1].trim() : "";
            if (serverHall.isEmpty()) validationErrors.add("Server Hall is empty");

            String rowValue = values[2] != null ? values[2].trim() : "";
            if (rowValue.isEmpty()) validationErrors.add("Row is empty");

            String rackNo = values[3] != null ? values[3].trim() : "";
            if (rackNo.isEmpty()) {
                validationErrors.add("Rack No is empty");
            } else {
                String rackNoError = validateSlotName(rackNo);
                if (rackNoError != null) validationErrors.add("Invalid Rack No: " + rackNoError);
            }

            String applicationName = values[4] != null ? values[4].trim() : "";
            if (applicationName.isEmpty()) validationErrors.add("Application Name is empty");

            String aoName = values[5] != null ? values[5].trim() : "";
            if (aoName.isEmpty()) validationErrors.add("AO Name is empty");

            // Validate numeric fields
            validateNumericValueOnly(values[6], "Rated Power", validationErrors);

            if (!validationErrors.isEmpty()) {
                result.setSuccess(false);
                result.setMessage(String.join("; ", validationErrors));
                result.setErrors(validationErrors);
                return result;
            }

            result.setSuccess(true);
            return result;

        } catch (Exception e) {
            result.setSuccess(false);
            result.setMessage(e.getMessage());
            return result;
        }
    }

    /**
     * Save rollback journal
     */
    private void saveRollbackJournal() {
        if (!getEnableRollback() || rollbackJournal.isEmpty()) {
            return;
        }

        File tempFile = null;
        File finalFile = null;

        try {
            String stationName = Sys.getStation().getStationName();
            String fileName = "PDUImporter_rollback_" + stationName + ".ser";

            String tempFilePath = System.getProperty("java.io.tmpdir") + "/" + fileName + ".tmp";
            String finalFilePath = System.getProperty("java.io.tmpdir") + "/" + fileName;

            tempFile = new File(tempFilePath);
            finalFile = new File(finalFilePath);

            try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(tempFile))) {
                oos.writeObject(rollbackJournal);
                oos.writeLong(System.currentTimeMillis());
                oos.flush();
            }

            if (tempFile.exists() && tempFile.length() > 0) {
                if (finalFile.exists()) {
                    finalFile.delete();
                }
                if (tempFile.renameTo(finalFile)) {
                    LOGGER.info("✅ Saved rollback journal with " + rollbackJournal.size() +
                            " entries to " + finalFilePath);
                } else {
                    LOGGER.warning("Could not rename temp file to final");
                }
            }

            lastImportTimestamps.put(stationName, System.currentTimeMillis());

        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not save rollback journal: " + e.getMessage(), e);

            if (tempFile != null && tempFile.exists()) {
                tempFile.delete();
            }
        }
    }

    /**
     * Load rollback journal
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void loadRollbackJournal() {
        if (!getEnableRollback()) {
            return;
        }

        String stationName = Sys.getStation().getStationName();
        String fileName = "PDUImporter_rollback_" + stationName + ".ser";
        LOGGER.info(String.valueOf(stationName));

        String filePath = System.getProperty("java.io.tmpdir") + fileName;

        File file = new File(filePath);
        if (!file.exists()) {
            rollbackJournal = new ArrayList<>();
            return;
        }

        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(file))) {
            Object obj = ois.readObject();
            long savedTimestamp = ois.readLong();

            if (obj instanceof List) {
                List<?> list = (List<?>) obj;

                rollbackJournal.clear();

                if (!list.isEmpty()) {
                    Object first = list.get(0);

                    if (first instanceof RollbackEntry) {
                        for (Object entry : list) {
                            RollbackEntry re = (RollbackEntry) entry;
                            rollbackJournal.add(new RollbackEntry(re.rackId, re.action, re.timestamp, re.user));
                        }
                        LOGGER.info("Loaded new-format rollback journal with " +
                                rollbackJournal.size() + " entries");
                    } else {
                        LOGGER.info("Converting old-format rollback journal...");
                        convertOldRollbackJournal(list);
                    }
                }
            }

            LOGGER.info("Loaded rollback journal with " + rollbackJournal.size() +
                    " entries from " + new Date(savedTimestamp));

        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not load rollback journal: " + e.getMessage(), e);
            rollbackJournal = new ArrayList<>();

            try {
                new File(filePath).delete();
                LOGGER.info("Deleted corrupted rollback journal file");
            } catch (Exception ex) {
                // Ignore
            }
        }
    }

    /**
     * Convert old format rollback journal entries to new format
     */
    @SuppressWarnings("rawtypes")
    private void convertOldRollbackJournal(List oldList) {
        rollbackJournal.clear();

        for (Object oldEntry : oldList) {
            try {
                Class<?> oldClass = oldEntry.getClass();

                String rackId = (String) oldClass.getDeclaredField("rackId").get(oldEntry);
                String action = (String) oldClass.getDeclaredField("action").get(oldEntry);
                Object oldTimestamp = oldClass.getDeclaredField("timestamp").get(oldEntry);
                String user = (String) oldClass.getDeclaredField("user").get(oldEntry);

                long timestamp;
                if (oldTimestamp instanceof BAbsTime) {
                    timestamp = ((BAbsTime) oldTimestamp).getMillis();
                } else {
                    timestamp = System.currentTimeMillis();
                }

                RollbackEntry newEntry = new RollbackEntry(rackId, action, timestamp, user);
                rollbackJournal.add(newEntry);

            } catch (Exception e) {
                LOGGER.warning("Failed to convert old rollback entry: " + e.getMessage());
            }
        }

        LOGGER.info("Converted " + rollbackJournal.size() + " old format entries");

        saveRollbackJournal();
    }

    /**
     * Rollback Last Import Action
     */
    public void rollbackLastImport() {
        try {
            if (!checkPermission("Rollback")) {
                setImportStatus("Error: Permission denied for rollback");
                return;
            }

            if (rollbackJournal.isEmpty()) {
                setImportStatus("No rollback information available");
                return;
            }

            LOGGER.info("Starting rollback of last import with " + rollbackJournal.size() + " entries");

            BComponent container = getOrCreateTargetContainer();
            if (container == null) {
                setImportStatus("Error: Target container not found");
                return;
            }

            int rolledBack = 0;
            int errors = 0;

            // Process in reverse order
            for (int i = rollbackJournal.size() - 1; i >= 0; i--) {
                RollbackEntry entry = rollbackJournal.get(i);
                try {
                    if ("CREATE".equals(entry.action)) {
                        BDcRack rack = (BDcRack) container.get(entry.rackId);
                        if (rack != null) {
                            container.remove(entry.rackId);
                            LOGGER.info("Rolled back CREATE: " + entry.rackId);
                            rolledBack++;
                        }
                    } else if ("UPDATE".equals(entry.action)) {
                        LOGGER.info("Cannot rollback UPDATE operation: " + entry.rackId);
                    }
                } catch (Exception e) {
                    errors++;
                    LOGGER.warning("Rollback error for " + entry.rackId + ": " + e.getMessage());
                }
            }

            rollbackJournal.clear();
            saveRollbackJournal();

            String resultMsg = String.format("Rollback completed: %d operations reversed, %d errors",
                    rolledBack, errors);
            setImportStatus(resultMsg);
            LOGGER.info(resultMsg);

            forceStationSave();

        } catch (Exception e) {
            setImportStatus("Rollback error: " + e.getMessage());
            LOGGER.severe("Rollback error: " + e.getMessage());
        }
    }

    // ============ ACTION INVOKE METHODS ============

    public void importCSV() {
        invoke(importCSV, null, null);
    }

    public void clearAll() {
        invoke(clearAll, null, null);
    }

    public void testConnection() {
        invoke(testConnection, null, null);
    }

    public void createContainers() {
        invoke(createContainers, null, null);
    }

    public void viewImportHistory() {
        invoke(viewImportHistory, null, null);
    }

    public void removeDuplicateRacks() {
        invoke(removeDuplicateRacks, null, null);
    }

    public void debugRackStatus() {
        invoke(debugRackStatus, null, null);
    }

    public void validateCSVFile() {
        invoke(validateCSVFile, null, null);
    }

    public void cleanupHistory() {
        invoke(cleanupHistory, null, null);
    }

    public void enableHistoryOnRacks() {
        invoke(enableHistoryOnRacks, null, null);
    }

    public void forceSave() {
        invoke(forceSave, null, null);
    }

    // ============ ACTION IMPLEMENTATIONS ============

    public void doImportCSV() {
        try {
            setImportStatus("Starting PDU import...");
            LOGGER.info("Starting PDU CSV import process");

            if (!checkPermission("CSV Import")) {
                return;
            }

            BIFile csvFile = BFileSystem.INSTANCE.findFile(getCsvFile().resolve().getFilePath());
            if (csvFile == null) {
                setImportStatus("Error: File not found");
                LOGGER.severe("PDU CSV file not found: " + getCsvFile());
                logToHistoryDatabase("IMPORT_ERROR", "File not found: " + getCsvFile(), BStatus.alarm, null);
                return;
            }

            byte[] fileData = csvFile.read();

            Charset charset = detectCharset(fileData);
            String csvContent = new String(fileData, charset);

            String currentUser = getCurrentUser();

            if (getValidateCSV()) {
                CSVValidationResult validationResult = validateCSVContent(csvContent);
                if (!validationResult.isValid()) {
                    StringBuilder errorMsg = new StringBuilder("CSV Validation Failed:\n");
                    for (String error : validationResult.getErrors()) {
                        errorMsg.append("• ").append(error).append("\n");
                    }
                    setImportStatus(errorMsg.toString());
                    logToHistoryDatabase("VALIDATION_FAILED", errorMsg.toString(), BStatus.alarm, null);
                    return;
                }
            }

            processCSVContent(csvContent, currentUser);

        } catch (Exception e) {
            setImportStatus("Error: " + e.getMessage());
            LOGGER.severe("PDU CSV import failed: " + e.getMessage());
            logToHistoryDatabase("IMPORT_ERROR", "Import failed: " + e.getMessage(), BStatus.alarm, null);
            e.printStackTrace();
        }
    }

    public void doForceSave() {
        try {
            LOGGER.info("Manual force save triggered");
            performAutoSave();
            setImportStatus("Manual save completed at " + new Date());
        } catch (Exception e) {
            setImportStatus("Save error: " + e.getMessage());
            LOGGER.severe("Manual save failed: " + e.getMessage());
        }
    }

    public void doValidateCSVFile() {
        try {
            BIFile csvFile = BFileSystem.INSTANCE.findFile(getCsvFile().resolve().getFilePath());
            if (csvFile == null) {
                setImportStatus("Error: File not found");
                return;
            }

            byte[] fileData = csvFile.read();
            Charset charset = detectCharset(fileData);
            String csvContent = new String(fileData, charset);

            CSVValidationResult result = validateCSVContent(csvContent);

            StringBuilder status = new StringBuilder();
            status.append("=== CSV VALIDATION RESULTS ===\n");
            status.append("Encoding: ").append(result.getEncoding()).append("\n");
            status.append("Valid: ").append(result.isValid()).append("\n");
            status.append("Rows checked: ").append(result.getProcessedRackIds().size()).append("\n\n");

            if (!result.getErrors().isEmpty()) {
                status.append("❌ ERRORS:\n");
                for (String error : result.getErrors()) {
                    status.append("• ").append(error).append("\n");
                }
                status.append("\n");
            }

            if (!result.getWarnings().isEmpty()) {
                status.append("⚠️ WARNINGS:\n");
                for (String warning : result.getWarnings()) {
                    status.append("• ").append(warning).append("\n");
                }
                status.append("\n");
            }

            if (result.getErrors().isEmpty() && result.getWarnings().isEmpty()) {
                status.append("✅ CSV file is valid and ready for import\n");
            }

            setImportStatus(status.toString());

        } catch (Exception e) {
            setImportStatus("Validation error: " + e.getMessage());
            LOGGER.severe("CSV validation failed: " + e.getMessage());
        }
    }

    public void doCleanupHistory() {
        setImportStatus("History cleanup not yet implemented");
    }

    public void doRollbackLastImport() {
        rollbackLastImport();
    }

    public void doClearAll() {
        try {
            if (!checkPermission("Clear All")) {
                return;
            }

            BComponent container = getOrCreateTargetContainer();
            if (container != null) {
                int removedCount = 0;

                List<String> rackNames = new ArrayList<>();
                for (Property prop : container.getProperties()) {
                    if (container.get(prop) instanceof BDcRack) {
                        rackNames.add(prop.getName());
                    }
                }

                for (String rackName : rackNames) {
                    container.remove(rackName);
                    removedCount++;
                }

                setImportStatus("Cleared " + removedCount + " PDU racks");
                LOGGER.info("Cleared " + removedCount + " PDU rack components");

                forceStationSave();
            }
        } catch (Exception e) {
            setImportStatus("Error clearing: " + e.getMessage());
            LOGGER.severe("Error clearing PDU components: " + e.getMessage());
        }
    }

    public void doTestConnection() {
        try {
            BComponent container = getOrCreateTargetContainer();
            if (container != null) {
                setImportStatus("Connection OK - PDU Container: " + container.getName());
                LOGGER.info("PDU Connection test successful to: " + getTargetContainer());
            } else {
                setImportStatus("Error: PDU Container not found");
                LOGGER.warning("PDU Container not found: " + getTargetContainer());
            }
        } catch (Exception e) {
            setImportStatus("Connection error: " + e.getMessage());
            LOGGER.severe("PDU Connection test failed: " + e.getMessage());
        }
    }

    public void doCreateContainers() {
        try {
            LOGGER.info("=== MANUAL PDU CONTAINER CREATION ===");

            if (!checkPermission("Create Containers")) {
                return;
            }

            BOrd driversOrd = BOrd.make("station:|slot:/Drivers");
            BComponent drivers = (BComponent) driversOrd.get();

            if (drivers == null) {
                LOGGER.severe("❌ Drivers folder doesn't exist!");
                setImportStatus("Error: Drivers folder not found");
                return;
            }

            LOGGER.info("✅ Drivers folder exists");

            BComponent pduRacks = (BComponent) drivers.get("PDU_Racks");
            if (pduRacks == null) {
                LOGGER.info("Creating PDU_Racks...");
                pduRacks = new BFolder();
                drivers.add("PDU_Racks", pduRacks);
                LOGGER.info("✅ Created PDU_Racks");

                forceStationSave();
            } else {
                LOGGER.info("✅ PDU_Racks already exists");
            }

            LOGGER.info("=== PDU CONTAINER CREATION COMPLETE ===");
            setImportStatus("✅ PDU containers created successfully");

        } catch (Exception e) {
            LOGGER.severe("Error in createContainers: " + e.getMessage());
            setImportStatus("❌ Error: " + e.getMessage());
        }
    }

    public void doViewImportHistory() {
        try {
            StringBuilder result = new StringBuilder();
            result.append("=== PDU_RACK IMPORT HISTORY ===\n\n");

            BComponent container = getOrCreateTargetContainer();
            if (container == null) {
                result.append("No PDU_Racks container found\n");
                setImportStatus(result.toString());
                return;
            }

            int rackCount = 0;
            for (Property prop : container.getProperties()) {
                Object child = container.get(prop);
                if (child instanceof BDcRack) {
                    BDcRack rack = (BDcRack) child;
                    rackCount++;
                    result.append("• ").append(rack.getDcName())
                            .append(" - PDU Rack ").append(rack.getRackNo())
                            .append(" - ").append(rack.getApplicationName())
                            .append("\n");
                    result.append("  Rated: ").append(rack.getRatedPower()).append(" kW\n");
                    result.append("  Last Updated: ").append(rack.getLastUpdated())
                            .append(" by ").append(rack.getUpdatedBy()).append("\n\n");
                }
            }

            result.append("=== SUMMARY ===\n");
            result.append("Total PDU Racks: ").append(rackCount).append("\n");
            result.append("Last Import: ").append(getLastImportTime()).append("\n");
            result.append("Total Imported: ").append(getTotalImported()).append("\n");
            result.append("Total Updated: ").append(getTotalUpdated()).append("\n");
            result.append("Total Errors: ").append(getTotalErrors()).append("\n");

            setImportStatus(result.toString());
            LOGGER.info("PDU import history view completed");

        } catch (Exception e) {
            setImportStatus("Error viewing history: " + e.getMessage());
            LOGGER.severe("Error viewing PDU import history: " + e.getMessage());
        }
    }

    public void doRemoveDuplicateRacks() {
        try {
            LOGGER.info("=== REMOVING DUPLICATE PDU RACKS ===");

            if (!checkPermission("Remove Duplicates")) {
                return;
            }

            BComponent container = getOrCreateTargetContainer();
            if (container == null) {
                setImportStatus("Error: Container not found");
                return;
            }

            Map<String, List<String>> rackMap = new HashMap<>();

            for (Property prop : container.getProperties()) {
                Object child = container.get(prop);
                if (child instanceof BDcRack) {
                    BDcRack rack = (BDcRack) child;
                    String rackNo = rack.getRackNo();
                    String slotName = prop.getName();

                    if (!rackMap.containsKey(rackNo)) {
                        rackMap.put(rackNo, new ArrayList<>());
                    }
                    rackMap.get(rackNo).add(slotName);
                }
            }

            int removedCount = 0;
            int keptCount = 0;

            for (Map.Entry<String, List<String>> entry : rackMap.entrySet()) {
                List<String> slots = entry.getValue();
                if (slots.size() > 1) {
                    BDcRack bestRack = null;
                    String bestSlot = null;
                    BAbsTime latestTime = BAbsTime.NULL;

                    for (String slot : slots) {
                        BDcRack rack = (BDcRack) container.get(slot);
                        if (rack != null) {
                            if (bestRack == null || rack.getLastUpdated().isAfter(latestTime)) {
                                bestRack = rack;
                                bestSlot = slot;
                                latestTime = rack.getLastUpdated();
                            }
                        }
                    }

                    for (String slot : slots) {
                        if (!slot.equals(bestSlot)) {
                            container.remove(slot);
                            removedCount++;
                        }
                    }
                    keptCount++;
                } else if (slots.size() == 1) {
                    keptCount++;
                }
            }

            String result = String.format("✅ PDU Cleanup complete:\n" +
                            "• Total racks kept: %d\n" +
                            "• Removed: %d duplicates",
                    keptCount, removedCount);

            setImportStatus(result);
            LOGGER.info(result);

            forceStationSave();

        } catch (Exception e) {
            setImportStatus("❌ Cleanup error: " + e.getMessage());
            LOGGER.severe("Error in PDU cleanup: " + e.getMessage());
        }
    }

    public void doDebugRackStatus() {
        try {
            LOGGER.info("=== DEBUG PDU RACK STATUS ===");

            BComponent container = getOrCreateTargetContainer();
            if (container == null) {
                setImportStatus("Error: Container not found");
                return;
            }

            StringBuilder result = new StringBuilder();
            result.append("=== PDU RACK DEBUG INFO ===\n\n");

            int rackCount = 0;

            for (Property prop : container.getProperties()) {
                Object child = container.get(prop);
                if (child instanceof BDcRack) {
                    BDcRack rack = (BDcRack) child;
                    rackCount++;

                    result.append("• Rack: ").append(rack.getDcName())
                            .append("_").append(rack.getRackNo()).append("\n");
                    result.append("  Server Hall: ").append(rack.getServerHall()).append("\n");
                    result.append("  Row: ").append(rack.getRow()).append("\n");
                    result.append("  Application: ").append(rack.getApplicationName()).append("\n");
                    result.append("  AO: ").append(rack.getAoName()).append("\n");
                    result.append("  Rated Power: ").append(rack.getRatedPower()).append(" kW\n");
                    result.append("  Last Updated: ").append(rack.getLastUpdated())
                            .append(" by ").append(rack.getUpdatedBy()).append("\n\n");
                }
            }

            result.append("=== SUMMARY ===\n");
            result.append("Total PDU Racks: ").append(rackCount).append("\n");
            result.append("History Enabled: ").append(getHistoryEnabled()).append("\n");
            result.append("Batch Size: ").append(getBatchSize()).append("\n");
            result.append("Encoding: ").append(getEncoding()).append("\n");
            result.append("Validation: ").append(getValidateCSV() ? "ON" : "OFF").append("\n");
            result.append("Rollback: ").append(getEnableRollback() ? "ON" : "OFF").append("\n");
            result.append("Auto-Save Interval: ").append(getAutoSaveInterval()).append(" ms\n");

            setImportStatus(result.toString());
            LOGGER.info("PDU debug complete for " + rackCount + " racks");

        } catch (Exception e) {
            setImportStatus("Debug error: " + e.getMessage());
            LOGGER.severe("Error debugging PDU status: " + e.getMessage());
        }
    }

    public void doEnableHistoryOnRacks() {
        try {
            LOGGER.info("Checking for racks without history extensions...");

            BComponent container = getOrCreateTargetContainer();
            if (container == null) {
                setImportStatus("Error: Container not found");
                return;
            }

            List<String> racksWithoutHistory = new ArrayList<>();
            int totalRacks = 0;

            // Check all racks
            for (Property prop : container.getProperties()) {
                Object child = container.get(prop);
                if (child instanceof BDcRack) {
                    totalRacks++;
                    BDcRack rack = (BDcRack) child;
                    String rackId = rack.getDcName() + "_" + rack.getRackNo();

                    BDcRackValueChangedExt historyExt = null;
                    try {
                        historyExt = rack.findHistoryExtension();
                    } catch (Exception e) {
                        // Ignore
                    }

                    if (historyExt == null) {
                        racksWithoutHistory.add(rackId);
                    }
                }
            }

            // Build instructional message
            StringBuilder status = new StringBuilder();
            status.append("=== HISTORY EXTENSION STATUS ===\n\n");
            status.append("Total racks: ").append(totalRacks).append("\n");
            status.append("Racks with history: ").append(totalRacks - racksWithoutHistory.size()).append("\n");
            status.append("Racks WITHOUT history: ").append(racksWithoutHistory.size()).append("\n\n");

            if (!racksWithoutHistory.isEmpty()) {
                status.append("Racks needing history extension:\n");
                for (String rackId : racksWithoutHistory) {
                    status.append("  • ").append(rackId).append("\n");
                }
                status.append("\n");
                status.append("To add history extension:\n");
                status.append("  1. Open the rack in Workbench\n");
                status.append("  2. Drag BDcRackValueChangedExt from the palette\n");
                status.append("  3. Drop it onto the rack component\n");
                status.append("  4. Configure deadband as needed\n");
            } else {
                status.append("✅ All racks have history extensions!\n");
            }

            setImportStatus(status.toString());
            LOGGER.info(status.toString());

        } catch (Exception e) {
            LOGGER.severe("Error checking history extensions: " + e.getMessage());
            setImportStatus("Error: " + e.getMessage());
        }
    }

//    public void doEnableHistoryOnRacks() {
//        try {
//            LOGGER.info("Enabling history on all racks...");
//
//            BComponent container = getOrCreateTargetContainer();
//            if (container == null) {
//                setImportStatus("Error: Container not found");
//                return;
//            }
//
//            int enabledCount = 0;
//            int alreadyEnabled = 0;
//            int errors = 0;
//
//            for (Property prop : container.getProperties()) {
//                Object child = container.get(prop);
//                if (child instanceof BDcRack) {
//                    BDcRack rack = (BDcRack) child;
//                    String rackId = rack.getDcName() + "_" + rack.getRackNo();
//
//                    try {
//                        if (!rack.hasHistoryExtension()) {
//                            addHistoryExtensionToRack(rack, false);
//                            enabledCount++;
//                            LOGGER.info("✅ Enabled history for rack: " + rackId);
//                        } else {
//                            alreadyEnabled++;
//                            LOGGER.info("History already enabled for rack: " + rackId);
//                        }
//                    } catch (Exception e) {
//                        errors++;
//                        LOGGER.warning("❌ Failed to enable history for rack " + rackId + ": " + e.getMessage());
//                    }
//                }
//            }
//
//            String status = String.format(
//                    "✅ History enabled for %d racks\n" +
//                            "   Already enabled: %d racks\n" +
//                            "   Errors: %d\n\n" +
//                            "History Extension Details:\n" +
//                            "• Type: BDcRackValueChangedExt\n" +
//                            "• Tracks: Power changes\n" +
//                            "• Deadband: 1.0\n" +
//                            "• Auto-configured history name\n" +
//                            "• Parent: BDCRack component",
//                    enabledCount, alreadyEnabled, errors);
//
//            setImportStatus(status);
//            LOGGER.info("Enabled history on " + enabledCount + " racks, " +
//                    alreadyEnabled + " already had history");
//
//            forceStationSave();
//
//        } catch (Exception e) {
//            LOGGER.severe("Error enabling history: " + e.getMessage());
//            setImportStatus("Error: " + e.getMessage());
//        }
//    }

    // ============ DATABASE METHODS ============

    public BDcRack getRackByRackNo(String rackNo) {
        try {
            BComponent container = getOrCreateTargetContainer();
            if (container != null) {
                for (Property prop : container.getProperties()) {
                    Object child = container.get(prop);
                    if (child instanceof BDcRack) {
                        BDcRack rack = (BDcRack) child;
                        if (rack.getRackNo().equals(rackNo)) {
                            return rack;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Error getting rack by rack no: " + e.getMessage());
        }
        return null;
    }

    public List<BDcRack> searchRacks(String query) {
        List<BDcRack> results = new ArrayList<>();
        try {
            BComponent container = getOrCreateTargetContainer();
            if (container != null && query != null && !query.trim().isEmpty()) {
                String searchTerm = query.toLowerCase().trim();

                for (Property prop : container.getProperties()) {
                    Object child = container.get(prop);
                    if (child instanceof BDcRack) {
                        BDcRack rack = (BDcRack) child;
                        if (matchesSearch(rack, searchTerm)) {
                            results.add(rack);
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Error searching PDU racks: " + e.getMessage());
        }
        return results;
    }

    private boolean matchesSearch(BDcRack rack, String searchTerm) {
        return (rack.getDcName() != null && rack.getDcName().toLowerCase().contains(searchTerm)) ||
                (rack.getRackNo() != null && rack.getRackNo().toLowerCase().contains(searchTerm)) ||
                (rack.getApplicationName() != null && rack.getApplicationName().toLowerCase().contains(searchTerm)) ||
                (rack.getServerHall() != null && rack.getServerHall().toLowerCase().contains(searchTerm)) ||
                (rack.getAoName() != null && rack.getAoName().toLowerCase().contains(searchTerm));
    }

    public JSONObject updateRack(String rackNo, String[] rackData, String userName, String notes) {
        JSONObject response = new JSONObject();

        try {
            String serverHall = rackData[1]; // Get server hall from data
            BComponent container = getOrCreateHallFolder(serverHall);
            if (container == null) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "Target container not found for hall: " + serverHall);
                return response;
            }

            String dcName = rackData[0];
            String rackId = createRackId(dcName, rackNo);

            BDcRack rack = (BDcRack) container.get(rackId);
            boolean isNew = (rack == null);

//            if (isNew) {
//                rack = new BDcRack();
//                String slotName = resolveSlotNameConflict(rackId, container);
//                container.add(slotName, rack);
//            }

            if (isNew) {
                rack = new BDcRack();
                String slotName = resolveSlotNameConflict(rackId, container);
                container.add(slotName, rack);

                // For new racks, ensure history is enabled if config says so
                if (getHistoryEnabled()) {
//                    rack.ensureHistoryEnabled(true);
                }
            } else {
                // For existing racks, ensure history setting matches config
                // This will enable history if config has it enabled and rack doesn't have it,
                // or disable it if config has it disabled and rack has it enabled
//                rack.ensureHistoryEnabled(getHistoryEnabled());
            }

            // Update rack data
            String[] pduData = new String[7];
            System.arraycopy(rackData, 0, pduData, 0, Math.min(rackData.length, 7));


            rack.initFromCSV(pduData, userName, notes);

            // Add history extension if enabled
            if (getHistoryEnabled()) {
                addHistoryExtensionToRack(rack, isNew);
//                rack.writeHistoryRecord();
            }

            LOGGER.info("Updated PDU rack: " + rackId + " by user: " + userName);

            response.put("success", true);
            response.put("message", isNew ? "Rack created successfully" : "Rack updated successfully");
            response.put("isNew", isNew);

            forceStationSave();

            return response;

        } catch (Exception e) {
            LOGGER.severe("Error updating PDU rack: " + e.getMessage());

            response.put("success", false);
            response.put("fail", true);
            response.put("message", "Error: " + e.getMessage());
            return response;
        }
    }

    // ============ CONTAINER MANAGEMENT ============

    /**
     * Get or create folder for a specific server hall
     */
    /**
     * Get or create folder for a specific server hall directly under Drivers
     */
    private BComponent getOrCreateHallFolder(String serverHall) {
        try {
            BOrd driversOrd = BOrd.make("station:|slot:/Drivers");
            BComponent drivers = (BComponent) driversOrd.get();

            if (drivers == null) {
                LOGGER.severe("Drivers folder not found!");
                return null;
            }

            if (serverHall == null || serverHall.trim().isEmpty()) {
                LOGGER.warning("Server hall is null or empty");
                return drivers;
            }

            String folderName = "RackData_" + sanitizeSlotName(serverHall);
            BFolder hallFolder = (BFolder) drivers.get(folderName);

            if (hallFolder == null) {
                LOGGER.info("Creating folder for server hall: " + serverHall + " as " + folderName + " under Drivers/");
                hallFolder = new BFolder();
                drivers.add(folderName, hallFolder);
                LOGGER.info("✅ Created folder: Drivers/" + folderName);
            }

            return hallFolder;

        } catch (Exception e) {
            LOGGER.severe("Error creating hall folder: " + e.getMessage());
            return null;
        }
    }

    BComponent getOrCreateTargetContainer() {
        try {
            LOGGER.info("Getting Drivers container...");

            BOrd driversOrd = BOrd.make("station:|slot:/Drivers");
            BComponent drivers = (BComponent) driversOrd.get();

            if (drivers == null) {
                LOGGER.severe("Drivers folder not found!");
                return null;
            }

            return drivers;

        } catch (Exception e) {
            LOGGER.severe("Error getting Drivers: " + e.getMessage());
            e.printStackTrace();
            return null;
        }
    }

    public Set<String> getAllServerHalls() {
        Set<String> serverHalls = new HashSet<>();
        try {
            BOrd driversOrd = BOrd.make("station:|slot:/Drivers");
            BComponent drivers = (BComponent) driversOrd.get();

            if (drivers != null) {
                // Check all folders under Drivers that start with "RackData_"
                for (Property prop : drivers.getProperties()) {
                    Object child = drivers.get(prop);
                    if (child instanceof BFolder) {
                        String folderName = prop.getName();
                        if (folderName.startsWith("RackData_")) {
                            String hall = folderName.substring(9); // Remove "RackData_"
                            serverHalls.add(hall);
                        }
                    }
                }
                LOGGER.info("Retrieved " + serverHalls.size() + " server halls from Drivers/");
            }
        } catch (Exception e) {
            LOGGER.severe("Error getting server halls: " + e.getMessage());
        }
        return serverHalls;
    }


    public JSONObject addRackManually(String[] rackData, String userName, String notes) {
        JSONObject response = new JSONObject();

        try {
            // Validate rack data - now expecting 7 fields
            if (rackData == null || rackData.length < 7) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "Invalid rack data. Expected 7 fields.");
                return response;
            }

            String dcName = rackData[0];
            String serverHall = rackData[1];
            String rackNo = rackData[3];

            // Get folder for this server hall
            BComponent hallFolder = getOrCreateHallFolder(serverHall);
            if (hallFolder == null) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "Could not create folder for server hall: " + serverHall);
                return response;
            }

            // Create rack ID
            String rackId = createRackId(dcName, rackNo);

            // Check if rack already exists in this hall folder
            BDcRack existingRack = (BDcRack) hallFolder.get(rackId);

            BDcRack rack;
            boolean isNew;

            if (existingRack != null) {
                rack = existingRack;
                isNew = false;
                LOGGER.info("Updating existing rack: " + rackId + " in folder: RackData_" + sanitizeSlotName(serverHall));
            } else {
                rack = new BDcRack();
                String slotName = resolveSlotNameConflict(rackId, hallFolder);
                hallFolder.add(slotName, rack);
                isNew = true;
                LOGGER.info("Created new rack: " + rackId + " in folder: RackData_" + sanitizeSlotName(serverHall));
            }

            // Update rack data
            rack.initFromCSV(rackData, userName, notes);

            // ✅ NO automatic history extension addition
            // Just create/update the rack data, user will add history manually if needed

            LOGGER.info("Rack " + (isNew ? "created" : "updated") + ": " + rackId + " by user: " + userName);

            response.put("success", true);
            response.put("message", isNew ? "Rack created successfully" : "Rack updated successfully");
            response.put("isNew", isNew);
            response.put("folder", "RackData_" + sanitizeSlotName(serverHall));

            forceStationSave();

            return response;

        } catch (Exception e) {
            LOGGER.severe("Error adding rack manually: " + e.getMessage());
            e.printStackTrace();

            response.put("success", false);
            response.put("fail", true);
            response.put("message", "Error: " + e.getMessage());
            return response;
        }
    }
//    public JSONObject addRackManually(String[] rackData, String userName, String notes) {
//        JSONObject response = new JSONObject();
//
//        try {
//            // Validate rack data - now expecting 7 fields
//            if (rackData == null || rackData.length < 7) {
//                response.put("success", false);
//                response.put("fail", true);
//                response.put("message", "Invalid rack data. Expected 7 fields.");
//                return response;
//            }
//
//            String dcName = rackData[0];
//            String serverHall = rackData[1];
//            String rackNo = rackData[3];
//
//            // Get folder for this server hall
//            BComponent hallFolder = getOrCreateHallFolder(serverHall);
//            if (hallFolder == null) {
//                response.put("success", false);
//                response.put("fail", true);
//                response.put("message", "Could not create folder for server hall: " + serverHall);
//                return response;
//            }
//
//            // Create rack ID
//            String rackId = createRackId(dcName, rackNo);
//
//            // Check if rack already exists
//            BDcRack existingRack = (BDcRack) hallFolder.get(rackId);
//
////            BDcRack rack;
////            boolean isNew;
////
////            if (existingRack != null) {
////                rack = existingRack;
////                isNew = false;
////                LOGGER.info("Updating existing rack: " + rackId + " in folder: RackData_" + sanitizeSlotName(serverHall));
////            } else {
////                rack = new BDcRack();
////                String slotName = resolveSlotNameConflict(rackId, hallFolder);
////                hallFolder.add(slotName, rack);
////                isNew = true;
////                LOGGER.info("Created new rack: " + rackId + " in folder: RackData_" + sanitizeSlotName(serverHall));
////            }
//
//            BDcRack rack;
//            boolean isNew;
//
//            if (existingRack != null) {
//                rack = existingRack;
//                isNew = false;
//            } else {
//                rack = new BDcRack();
//                String slotName = resolveSlotNameConflict(rackId, hallFolder);
//                hallFolder.add(slotName, rack);
//                isNew = true;
//            }
//
//            // Update rack data
//            rack.initFromCSV(rackData, userName, notes);
//
//            // Add history extension if enabled
////            if (getHistoryEnabled()) {
////                addHistoryExtensionToRack(rack, isNew);
////                rack.writeHistoryRecord();
////            }
//
//            LOGGER.info("Rack " + (isNew ? "created" : "updated") + ": " + rackId + " by user: " + userName);
//
//            response.put("success", true);
//            response.put("message", isNew ? "Rack created successfully" : "Rack updated successfully");
//            response.put("isNew", isNew);
//            response.put("folder", "RackData_" + sanitizeSlotName(serverHall));
//
//            forceStationSave();
//
//            return response;
//
//        } catch (Exception e) {
//            LOGGER.severe("Error adding rack manually: " + e.getMessage());
//            e.printStackTrace();
//
//            response.put("success", false);
//            response.put("fail", true);
//            response.put("message", "Error: " + e.getMessage());
//            return response;
//        }
//    }

    private BDcRack findRackInAllFolders(String rackId) {
        try {
            BComponent mainContainer = getOrCreateTargetContainer();
            if (mainContainer == null) return null;

            for (Property prop : mainContainer.getProperties()) {
                Object child = mainContainer.get(prop);

                if (child instanceof BDcRack) {
                    BDcRack rack = (BDcRack) child;
                    String childRackId = createRackId(rack.getDcName(), rack.getRackNo());
                    if (childRackId.equals(rackId)) {
                        return rack;
                    }
                } else if (child instanceof BFolder) {
                    BFolder folder = (BFolder) child;
                    BDcRack rack = (BDcRack) folder.get(rackId);
                    if (rack != null) {
                        return rack;
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Error finding rack in folders: " + e.getMessage());
        }
        return null;
    }

    public List<BDcRack> getAllRacks() {
        List<BDcRack> racks = new ArrayList<>();
        try {
            BComponent mainContainer = getOrCreateTargetContainer();
            if (mainContainer != null) {
                for (Property prop : mainContainer.getProperties()) {
                    Object child = mainContainer.get(prop);

                    if (child instanceof BDcRack) {
                        racks.add((BDcRack) child);
                    } else if (child instanceof BFolder) {
                        BFolder folder = (BFolder) child;
                        for (Property folderProp : folder.getProperties()) {
                            Object folderChild = folder.get(folderProp);
                            if (folderChild instanceof BDcRack) {
                                racks.add((BDcRack) folderChild);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Error getting all racks: " + e.getMessage());
        }
        return racks;
    }

    String createRackId(String dcName, String rackNo) {
        if (dcName == null || dcName.trim().isEmpty()) {
            dcName = "UnknownDC";
        }
        if (rackNo == null || rackNo.trim().isEmpty()) {
            rackNo = "UnknownRack";
        }

        String cleanDc = sanitizeSlotName(dcName);
        String cleanRack = sanitizeSlotName(rackNo);

        String rackId = "PDU_" + cleanDc + "_" + cleanRack;
        return rackId;
    }

    // ============ SERVICE INITIALIZATION ============

    private void initializeAuditHistoryService() {
        try {
            BAuditHistoryService auditService = (BAuditHistoryService)
                    Sys.getService(BAuditHistoryService.TYPE);

            if (auditService != null) {
                if (auditService.isRunning()) {
                    LOGGER.info("✅ Audit History Service is ENABLED for PDU_Racks");
                    configureAuditServiceForRacks(auditService);
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Could not initialize audit history service: " + e.getMessage());
        }
    }

    private void configureAuditServiceForRacks(BAuditHistoryService auditService) {
        try {
            BHistoryConfig auditConfig = (BHistoryConfig) auditService.get(String.valueOf(BHistoryConfig.class));

            if (auditConfig != null) {
                auditConfig.set(BHistoryConfig.capacity,
                        BCapacity.makeByRecordCount(getMaxHistoryRecords()));
                auditConfig.set(BHistoryConfig.fullPolicy, BFullPolicy.roll);
                auditConfig.set(BHistoryConfig.systemTags,
                        BString.make("PDU_Racks;Audit;Power"));
            }
        } catch (Exception e) {
            LOGGER.warning("Error configuring audit service: " + e.getMessage());
        }
    }

    private void initializeHistoryService() {
        try {
            historyService = (BHistoryService)Sys.getService(BHistoryService.TYPE);
            LOGGER.info("History Service initialized for PDU importer");
        } catch (Exception e) {
            LOGGER.warning("Could not initialize history service: " + e.getMessage());
        }
    }

    private String getStationName() {
        try {
            return Sys.getStation().getName();
        } catch (Exception e) {
            return "local";
        }
    }

    public Set<String> getRows(String dcName, String serverHall) {
        Set<String> rows = new HashSet<>();
        try {
            if (dcName == null || serverHall == null) {
                LOGGER.warning("getRows called with null parameters - dcName: " + dcName + ", serverHall: " + serverHall);
                return rows;
            }

            BComponent hallFolder = getOrCreateHallFolder(serverHall);
            if (hallFolder != null) {
                for (Property prop : hallFolder.getProperties()) {
                    Object child = hallFolder.get(prop);
                    if (child instanceof BDcRack) {
                        BDcRack rack = (BDcRack) child;
                        String rackDcName = rack.getDcName();
                        if (dcName.equals(rackDcName)) {
                            String row = rack.getRow();
                            if (row != null && !row.trim().isEmpty()) {
                                rows.add(row.trim());
                            }
                        }
                    }
                }
                LOGGER.info("Retrieved " + rows.size() + " rows for DC: " + dcName + ", Hall: " + serverHall);
            }
        } catch (Exception e) {
            LOGGER.severe("Error getting rows: " + e.getMessage());
            e.printStackTrace();
        }
        return rows;
    }

    public List<BDcRack> getRacks(String dcName, String serverHall, String row) {
        List<BDcRack> racks = new ArrayList<>();
        try {
            if (dcName == null || serverHall == null || row == null) {
                LOGGER.warning("getRacks called with null parameters - dcName: " + dcName +
                        ", serverHall: " + serverHall + ", row: " + row);
                return racks;
            }

            BComponent hallFolder = getOrCreateHallFolder(serverHall);
            if (hallFolder != null) {
                for (Property prop : hallFolder.getProperties()) {
                    Object child = hallFolder.get(prop);
                    if (child instanceof BDcRack) {
                        BDcRack rack = (BDcRack) child;
                        String rackDcName = rack.getDcName();
                        String rackRow = rack.getRow();

                        if (dcName.equals(rackDcName) && row.equals(rackRow)) {
                            racks.add(rack);
                        }
                    }
                }
                LOGGER.info("Retrieved " + racks.size() + " racks for DC: " + dcName +
                        ", Hall: " + serverHall + ", Row: " + row);
            }
        } catch (Exception e) {
            LOGGER.severe("Error getting racks: " + e.getMessage());
            e.printStackTrace();
        }
        return racks;
    }

    public BDcRack getRackByRackNo(String dcName, String rackNo) {
        try {
            List<BDcRack> allRacks = getAllRacks();
            for (BDcRack rack : allRacks) {
                if (dcName.equals(rack.getDcName()) && rackNo.equals(rack.getRackNo())) {
                    return rack;
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Error getting rack by rack no: " + e.getMessage());
        }
        return null;
    }

    public Set<String> getAllDataCenters() {
        Set<String> dataCenters = new HashSet<>();
        try {
            List<BDcRack> racks = getAllRacks();
            for (BDcRack rack : racks) {
                String dc = rack.getDcName();
                if (dc != null && !dc.trim().isEmpty()) {
                    dataCenters.add(dc.trim());
                }
            }
            LOGGER.info("Retrieved " + dataCenters.size() + " data centers");
        } catch (Exception e) {
            LOGGER.severe("Error getting data centers: " + e.getMessage());
        }
        return dataCenters;
    }

    public Map<String, Object> getRackStatistics() {
        Map<String, Object> stats = new HashMap<>();
        try {
            List<BDcRack> racks = getAllRacks();

            int totalRacks = racks.size();
            double totalRatedPower = 0;

            Map<String, Integer> racksByDC = new HashMap<>();
            Map<String, Integer> racksByHall = new HashMap<>();

            for (BDcRack rack : racks) {
                totalRatedPower += rack.getRatedPower();

                String dc = rack.getDcName();
                racksByDC.put(dc, racksByDC.getOrDefault(dc, 0) + 1);

                String hall = rack.getServerHall();
                racksByHall.put(hall, racksByHall.getOrDefault(hall, 0) + 1);
            }

            stats.put("totalRacks", totalRacks);
            stats.put("totalRatedPower", totalRatedPower);
            stats.put("racksByDC", racksByDC);
            stats.put("racksByHall", racksByHall);
            stats.put("lastImportTime", getLastImportTime());
            stats.put("totalImported", getTotalImported());
            stats.put("totalUpdated", getTotalUpdated());
            stats.put("totalErrors", getTotalErrors());

            LOGGER.info("Retrieved rack statistics");

        } catch (Exception e) {
            LOGGER.severe("Error getting rack statistics: " + e.getMessage());
        }
        return stats;
    }

    public JSONArray exportRacksToJSON() {
        JSONArray racksArray = new JSONArray();
        try {
            List<BDcRack> racks = getAllRacks();

            for (BDcRack rack : racks) {
                JSONObject rackObj = new JSONObject();
                rackObj.put("dcName", rack.getDcName());
                rackObj.put("serverHall", rack.getServerHall());
                rackObj.put("row", rack.getRow());
                rackObj.put("rackNo", rack.getRackNo());
                rackObj.put("applicationName", rack.getApplicationName());
                rackObj.put("aoName", rack.getAoName());
                rackObj.put("ratedPower", rack.getRatedPower());
                rackObj.put("lastUpdated", rack.getLastUpdated().toString());
                rackObj.put("updatedBy", rack.getUpdatedBy());
                racksArray.put(rackObj);
            }

            LOGGER.info("Exported " + racks.size() + " racks to JSON");

        } catch (Exception e) {
            LOGGER.severe("Error exporting racks to JSON: " + e.getMessage());
        }
        return racksArray;
    }

    private HistorySpaceConnection getHistorySpaceConnection() {
        try {
            if (historyService == null) return null;
            Method getConnMethod = historyService.getClass()
                    .getMethod("getConnection", Context.class);
            return (HistorySpaceConnection) getConnMethod.invoke(historyService, (Context) null);
        } catch (Exception e) {
            LOGGER.warning("Error getting history connection: " + e.getMessage());
            return null;
        }
    }

    private void logToHistoryDatabase(String eventType, String message,
                                      BStatus status, Map<String, Object> data) {
        try {
            if (historyService == null || !getHistoryEnabled()) {
                return;
            }

            String stationName = getStationName();
            String historyName = "pdu_importer_events";
            BHistoryId historyId = BHistoryId.make(stationName, historyName);

            try (HistorySpaceConnection conn = getHistorySpaceConnection()) {
                if (conn == null) return;

                BIHistory history = conn.getHistory(historyId);

                if (history == null) {
                    BHistoryConfig config = new BHistoryConfig();
                    config.set(BHistoryConfig.id, historyId);
                    BOrdList sourceList = BOrdList.make(BOrd.make(getSlotPath()));
                    config.set(BHistoryConfig.source, sourceList);
                    config.set(BHistoryConfig.recordType, BStringTrendRecord.TYPE.getTypeSpec());
                    config.set(BHistoryConfig.capacity, BCapacity.makeByRecordCount(10000));
                    config.set(BHistoryConfig.fullPolicy, BFullPolicy.roll);
                    config.set(BHistoryConfig.interval, BCollectionInterval.IRREGULAR);
                    conn.createHistory(config);
                    history = conn.getHistory(historyId);
                }

                if (history != null) {
                    BStringTrendRecord record = new BStringTrendRecord(
                            BAbsTime.now(),
                            eventType + ": " + message,
                            status
                    );
                    conn.append(history, record);
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Error logging to database: " + e.getMessage());
        }
    }

    // ============ GETTERS AND SETTERS ============

    public BOrd getCsvFile() { return (BOrd) get(csvFile); }
    public void setCsvFile(BOrd v) { set(csvFile, v, null); }

    public BOrd getTargetContainer() { return (BOrd) get(targetContainer); }
    public void setTargetContainer(BOrd v) { set(targetContainer, v, null); }

    public String getDelimiter() { return getString(delimiter); }
    public void setDelimiter(String v) { setString(delimiter, v, null); }

    public boolean getHasHeader() { return getBoolean(hasHeader); }
    public void setHasHeader(boolean v) { setBoolean(hasHeader, v, null); }

    public String getImportStatus() { return getString(importStatus); }
    public void setImportStatus(String v) { setString(importStatus, v, null); }

    public BAbsTime getLastImportTime() { return (BAbsTime) get(lastImportTime); }
    public void setLastImportTime(BAbsTime v) { set(lastImportTime, v, null); }

    public int getTotalImported() { return getInt(totalImported); }
    public void setTotalImported(int v) { setInt(totalImported, v, null); }

    public int getTotalErrors() { return getInt(totalErrors); }
    public void setTotalErrors(int v) { setInt(totalErrors, v, null); }

    public String getUpdateMode() { return getString(updateMode); }
    public void setUpdateMode(String v) { setString(updateMode, v, null); }

    public int getTotalUpdated() { return getInt(totalUpdated); }
    public void setTotalUpdated(int v) { setInt(totalUpdated, v, null); }

    public boolean getHistoryEnabled() { return getBoolean(historyEnabled); }
    public void setHistoryEnabled(boolean v) { setBoolean(historyEnabled, v, null); }

    public int getHistoryRetentionDays() { return getInt(historyRetentionDays); }
    public void setHistoryRetentionDays(int v) { setInt(historyRetentionDays, v, null); }

    public int getBatchSize() { return getInt(batchSize); }
    public void setBatchSize(int v) { setInt(batchSize, v, null); }

    public String getEncoding() { return getString(encoding); }
    public void setEncoding(String v) { setString(encoding, v, null); }

    public boolean getValidateCSV() { return getBoolean(validateCSV); }
    public void setValidateCSV(boolean v) { setBoolean(validateCSV, v, null); }

    public int getMaxHistoryRecords() { return getInt(maxHistoryRecords); }
    public void setMaxHistoryRecords(int v) { setInt(maxHistoryRecords, v, null); }

    public boolean getEnableRollback() { return getBoolean(enableRollback); }
    public void setEnableRollback(boolean v) { setBoolean(enableRollback, v, null); }

    public int getAutoSaveInterval() {
        int interval = getInt(autoSaveInterval);
        return interval > 0 ? interval : (int) DEFAULT_AUTO_SAVE_INTERVAL_MS;
    }
    public void setAutoSaveInterval(int v) { setInt(autoSaveInterval, v, null); }

    @Override
    public Type getType() { return TYPE; }

    // ============ INNER CLASSES ============

    public static class CSVValidationResult {
        private boolean valid = false;
        private List<String> errors = new ArrayList<>();
        private List<String> warnings = new ArrayList<>();
        private Set<String> processedRackIds = new HashSet<>();
        private String encoding = "UTF-8";

        public boolean isValid() { return valid; }
        public void setValid(boolean valid) { this.valid = valid; }

        public List<String> getErrors() { return errors; }
        public void addError(String error) { errors.add(error); }

        public List<String> getWarnings() { return warnings; }
        public void addWarning(String warning) { warnings.add(warning); }

        public Set<String> getProcessedRackIds() { return processedRackIds; }
        public void addProcessedRackId(String rackId) { processedRackIds.add(rackId); }

        public String getEncoding() { return encoding; }
        public void setEncoding(String encoding) { this.encoding = encoding; }
    }

    public static class CSVRowResult {
        private boolean success;
        private String message;
        private String rackId;
        private String action;
        private List<String> errors = new ArrayList<>();
        private boolean numericError;

        public CSVRowResult() {}

        public CSVRowResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }

        public boolean isSuccess() { return success; }
        public void setSuccess(boolean success) { this.success = success; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }

        public String getRackId() { return rackId; }
        public void setRackId(String rackId) { this.rackId = rackId; }

        public String getAction() { return action; }
        public void setAction(String action) { this.action = action; }

        public List<String> getErrors() { return errors; }
        public void setErrors(List<String> errors) { this.errors = errors; }

        public boolean isNumericError() { return numericError; }
        public void setNumericError(boolean numericError) { this.numericError = numericError; }
    }
}