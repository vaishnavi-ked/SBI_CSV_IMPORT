package com.kedtech.sbicsvimport;

import com.tridium.json.JSONArray;
import com.tridium.json.JSONObject;
import com.tridium.sys.station.BStationSaveJob;

import javax.baja.job.BIJobService;
import javax.baja.job.BJob;
import javax.baja.job.BJobService;
import javax.baja.naming.BOrd;
import javax.baja.sys.*;
import javax.baja.user.BUser;
import javax.baja.util.BFolder;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;

public class PDURackService {

    private static final Logger LOGGER = Logger.getLogger("pdu-rack-service");

    // Conflict resolution members
    private static final ReentrantLock importLock = new ReentrantLock();
    private static final AtomicBoolean isImporting = new AtomicBoolean(false);

    // Save tracking
    private static final AtomicBoolean isSaveScheduled = new AtomicBoolean(false);
    private static Timer saveTimer = null;
    private static final long SAVE_DELAY_MS = 5000;
    private static final long MAX_SAVE_INTERVAL_MS = 30000;

    // Valid rack name pattern
    private static final String VALID_NAME_PATTERN = "^[a-zA-Z0-9_\\-]+$";
    private static final int MAX_NAME_LENGTH = 64;
    private static final int MAX_BATCH_SIZE = 500;

    // Cache for network structure
    private static Map<String, Map<String, Set<String>>> networkCache = null;
    private static long lastCacheUpdate = 0;
    private static final long CACHE_TTL = 60000; // 1 minute cache TTL

    public PDURackService() {
        LOGGER.info("PDURackService initialized");
        initializeSaveTimer();
        refreshNetworkCache();
    }

    private synchronized void initializeSaveTimer() {
        if (saveTimer == null) {
            saveTimer = new Timer("PDURackService-SaveTimer", true);
            LOGGER.info("Save timer initialized");
        }
    }

    private void scheduleSave() {
        if (isSaveScheduled.compareAndSet(false, true)) {
            LOGGER.fine("Scheduling station save in " + SAVE_DELAY_MS + "ms");

            saveTimer.schedule(new TimerTask() {
                @Override
                public void run() {
                    try {
                        BIJobService jobService = (BIJobService) Sys.getService(BIJobService.TYPE);
                        if (jobService != null) {
                            BStationSaveJob saveJob = new BStationSaveJob();
                            jobService.submit(saveJob, null);
                            LOGGER.info("✅ Station save completed");
                        } else {
                            LOGGER.warning("Job service not available for save");
                            try {
                                BStation station = Sys.getStation();
                                if (station != null) {
                                    java.lang.reflect.Method saveMethod = station.getClass().getMethod("save");
                                    saveMethod.invoke(station);
                                    LOGGER.info("✅ Station saved directly");
                                }
                            } catch (Exception e2) {
                                LOGGER.warning("Direct station save failed: " + e2.getMessage());
                            }
                        }
                    } catch (Exception e) {
                        LOGGER.log(Level.WARNING, "Error during station save", e);
                    } finally {
                        isSaveScheduled.set(false);
                    }
                }
            }, SAVE_DELAY_MS);
        }
    }

    private void forceStationSave() {
        try {
            LOGGER.info("=== FORCING STATION SAVE ===");
            BIJobService jobService = (BIJobService) Sys.getService(BIJobService.TYPE);
            if (jobService != null) {
                BStationSaveJob saveJob = new BStationSaveJob();
                jobService.submit(saveJob, null);
                LOGGER.info("✅ Station save job submitted successfully");
            } else {
                LOGGER.warning("Job service not available");
                try {
                    BStation station = Sys.getStation();
                    if (station != null) {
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

    // ============ NETWORK STRUCTURE DISCOVERY ============

    /**
     * Get the NiagaraNetwork (as BComponent - it's a network, not a folder) from the running station
     */
    private BComponent getNiagaraNetwork() {
        try {
            BStation station = Sys.getStation();
            if (station != null) {
                BComponent drivers = (BComponent) station.get("Drivers");
                if (drivers != null) {
                    BComponent niagaraNetwork = drivers.get("NiagaraNetwork").asComponent();
                    if (niagaraNetwork != null) {
                        LOGGER.info("Found NiagaraNetwork");
                        return niagaraNetwork;
                    }
                }
            }
            LOGGER.warning("NiagaraNetwork not found in the running station");
            return null;
        } catch (Exception e) {
            LOGGER.severe("Error accessing NiagaraNetwork: " + e.getMessage());
            return null;
        }
    }

    /**
     * Get all HYD devices from NiagaraNetwork - iterate through all children
     */
    private List<BComponent> getHydDevicesFromNetwork() {
        List<BComponent> devices = new ArrayList<>();
        try {
            BComponent niagaraNetwork = getNiagaraNetwork();
            if (niagaraNetwork != null) {
                // Iterate through all children of NiagaraNetwork (these are devices)
                for (Property prop : niagaraNetwork.getProperties()) {
                    Object child = niagaraNetwork.get(prop);
                    if (child instanceof BComponent) {
                        BComponent device = (BComponent) child;
                        String deviceName = device.getName();
                        // Only process devices starting with "HYD"
                        if (deviceName != null && deviceName.startsWith("HYD")) {
                            devices.add(device);
                            LOGGER.fine("Found HYD device: " + deviceName);
                        }
                    }
                }
            }
            LOGGER.info("Found " + devices.size() + " HYD devices in NiagaraNetwork");
        } catch (Exception e) {
            LOGGER.severe("Error getting devices from network: " + e.getMessage());
        }
        return devices;
    }

    /**
     * Refresh the network cache by scanning all HYD devices in NiagaraNetwork
     * Structure: Device -> points -> Row folders (e.g., FFSH1CGNWA) -> Rack folders (e.g., A01)
     */
    public synchronized void refreshNetworkCache() {
        LOGGER.info("Refreshing network cache from running station...");
        Map<String, Map<String, Set<String>>> newCache = new ConcurrentHashMap<>();

        try {
            List<BComponent> devices = getHydDevicesFromNetwork();
            if (devices.isEmpty()) {
                LOGGER.warning("No HYD devices found in NiagaraNetwork");
                return;
            }

            int deviceCount = 0;
            int totalRacksFound = 0;

            for (BComponent device : devices) {
                String deviceName = device.getName();
                LOGGER.info("Processing device: " + deviceName);
                deviceCount++;

                // Extract server hall from device name (e.g., HYD0102SH1TJC01 -> SH1)
                String serverHall = extractServerHallFromDeviceName(deviceName);
                if (serverHall == null || serverHall.isEmpty()) {
                    LOGGER.fine("Skipping device " + deviceName + " - no server hall found");
                    continue;
                }

                // Get points folder from device
                BComponent pointsFolder = device.get("points").asComponent();

                if (pointsFolder != null) {
                    int racksInDevice = 0;

                    // Iterate through all children of points folder (these are row folders like FFSH1CGNWA)
                    for (Property pointsProp : pointsFolder.getProperties()) {
                        Object pointsChild = pointsFolder.get(pointsProp);
                        if (pointsChild instanceof BComponent) {
                            String rowName = pointsProp.getName();
                            BComponent rowComponent = (BComponent) pointsChild;

                            Set<String> racksInRow = new HashSet<>();

                            // Iterate through all children of row folder (these are rack folders like A01, A02, etc.)
                            for (Property rackProp : rowComponent.getProperties()) {
                                Object rackChild = rowComponent.get(rackProp);
                                if (rackChild instanceof BComponent) {
                                    String rackName = rackProp.getName();
                                    racksInRow.add(rackName);
                                    racksInDevice++;
                                }
                            }

                            if (!racksInRow.isEmpty()) {
                                // Add to cache structure - using Set to avoid duplicates across devices
                                // Add to cache structure - serverHall is now a number like "1", "2", etc.
                                newCache.computeIfAbsent(serverHall, k -> new ConcurrentHashMap<>())
                                        .computeIfAbsent(rowName, k -> new HashSet<>())
                                        .addAll(racksInRow);

                                LOGGER.fine("Added " + racksInRow.size() + " racks for " + serverHall + "/" + rowName);
                                totalRacksFound += racksInRow.size();
                            }
                        }
                    }

                    LOGGER.info("Device " + deviceName + " (Server Hall: " + serverHall + ") found " + racksInDevice + " racks");
                }
            }

            networkCache = newCache;
            lastCacheUpdate = System.currentTimeMillis();
            LOGGER.info("Network cache refreshed. Found " + deviceCount + " devices, " +
                    networkCache.size() + " server halls, " + totalRacksFound + " total racks");

            // Log the structure for debugging
            for (Map.Entry<String, Map<String, Set<String>>> hallEntry : networkCache.entrySet()) {
                LOGGER.info("Server Hall: " + hallEntry.getKey()); // This will now show "1", "2", etc.
                for (Map.Entry<String, Set<String>> rowEntry : hallEntry.getValue().entrySet()) {
                    LOGGER.info("  ├── Row: " + rowEntry.getKey() + " - " + rowEntry.getValue().size() + " racks");
                    int rackCount = 0;
                    for (String rack : rowEntry.getValue()) {
                        if (rackCount < 5) {
                            LOGGER.info("  │    └── Rack: " + rack);
                        }
                        rackCount++;
                    }
                    if (rowEntry.getValue().size() > 5) {
                        LOGGER.info("  │    └── ... and " + (rowEntry.getValue().size() - 5) + " more racks");
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.severe("Error refreshing network cache: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Get the cached network structure, refreshing if needed
     */
    private Map<String, Map<String, Set<String>>> getNetworkStructure() {
        if (networkCache == null || (System.currentTimeMillis() - lastCacheUpdate) > CACHE_TTL) {
            refreshNetworkCache();
        }
        return networkCache;
    }

    /**
     * Extract server hall from device name (e.g., HYD0102SH1TJC01 -> SH1)
     * Only extract the SH number, not the full device name
     */
    /**
     * Extract server hall number from device name (e.g., HYD0102SH1TJC01 -> 1)
     * Returns just the number, not "SH1"
     */
    private String extractServerHallFromDeviceName(String deviceName) {
        if (deviceName == null || deviceName.isEmpty()) return null;

        // Look for SH pattern followed by number (SH1, SH2, SH3, etc.)
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("SH(\\d+)", java.util.regex.Pattern.CASE_INSENSITIVE);
        java.util.regex.Matcher matcher = pattern.matcher(deviceName);

        if (matcher.find()) {
            return matcher.group(1);  // Return just the number, not "SH" + number
        }
        return null;
    }
    /**
     * Get all server halls from network cache
     */
    public Set<String> getAllServerHallsFromNetwork() {
        Map<String, Map<String, Set<String>>> structure = getNetworkStructure();
        return structure != null ? structure.keySet() : new HashSet<>();
    }

    /**
     * Get all rows for a specific server hall from network cache
     */
    public Set<String> getRowsFromNetwork(String serverHall) {
        Map<String, Map<String, Set<String>>> structure = getNetworkStructure();
        if (structure != null && structure.containsKey(serverHall)) {
            return structure.get(serverHall).keySet();
        }
        return new HashSet<>();
    }

    /**
     * Get all racks for a specific row in a specific server hall
     */
    public Set<String> getRacksFromNetwork(String serverHall, String row) {
        Map<String, Map<String, Set<String>>> structure = getNetworkStructure();
        if (structure != null && structure.containsKey(serverHall)) {
            Map<String, Set<String>> rows = structure.get(serverHall);
            if (rows.containsKey(row)) {
                return rows.get(row);
            }
        }
        return new HashSet<>();
    }

    /**
     * Validate if a path exists in the network
     * Checks: server hall -> row -> rack
     */
    public boolean validateNetworkPath(String serverHall, String row, String rack) {
        Set<String> racks = getRacksFromNetwork(serverHall, row);
        return racks != null && racks.contains(rack);
    }

    /**
     * Validate server hall exists
     */
    public boolean validateServerHall(String serverHall) {
        Set<String> halls = getAllServerHallsFromNetwork();
        return halls.contains(serverHall);
    }

    /**
     * Validate row exists in server hall
     */
    public boolean validateRow(String serverHall, String row) {
        Set<String> rows = getRowsFromNetwork(serverHall);
        return rows.contains(row);
    }

    /**
     * Validate rack exists in row
     */
    public boolean validateRack(String serverHall, String row, String rack) {
        Set<String> racks = getRacksFromNetwork(serverHall, row);
        return racks.contains(rack);
    }

    /**
     * Get complete network structure as JSON for UI dropdowns
     */
    public JSONObject getExistingDataFromNetwork() {
        JSONObject response = new JSONObject();
        try {
            JSONArray serverHallsArray = new JSONArray();
            Map<String, Map<String, Set<String>>> structure = getNetworkStructure();

            if (structure != null) {
                List<String> sortedHalls = new ArrayList<>(structure.keySet());
                Collections.sort(sortedHalls);

                for (String hallNumber : sortedHalls) {
                    JSONObject hallObj = new JSONObject();
                    hallObj.put("name", hallNumber);
                    hallObj.put("value", hallNumber);
                    hallObj.put("displayName", "Server Hall " + hallNumber);
                    serverHallsArray.put(hallObj);
                }
            }

            response.put("success", true);
            response.put("serverHalls", serverHallsArray);
            response.put("lastUpdated", new Date().toString());
            LOGGER.info("Retrieved " + (structure != null ? structure.size() : 0) + " server halls");
        } catch (Exception e) {
            LOGGER.severe("Error getting existing data: " + e.getMessage());
            e.printStackTrace();
            response.put("success", false);
            response.put("message", e.getMessage());
        }
        return response;
    }
    /**
     * Get all devices from NiagaraNetwork with their structure for debugging
     */
    public JSONObject getAllDevices() {
        JSONObject response = new JSONObject();
        try {
            JSONArray devicesArray = new JSONArray();
            List<BComponent> devices = getHydDevicesFromNetwork();

            for (BComponent device : devices) {
                JSONObject deviceObj = new JSONObject();
                String deviceName = device.getName();
                deviceObj.put("name", deviceName);
                deviceObj.put("serverHall", extractServerHallFromDeviceName(deviceName));

                // Get device structure
                JSONObject structureObj = new JSONObject();
                BComponent pointsFolder = device.get("points").asComponent();

                if (pointsFolder != null) {
                    JSONObject rowsObj = new JSONObject();
                    for (Property pointsProp : pointsFolder.getProperties()) {
                        Object pointsChild = pointsFolder.get(pointsProp);
                        if (pointsChild instanceof BComponent) {
                            String rowName = pointsProp.getName();
                            JSONArray racksArray = new JSONArray();
                            BComponent rowComponent = (BComponent) pointsChild;

                            for (Property rackProp : rowComponent.getProperties()) {
                                Object rackChild = rowComponent.get(rackProp);
                                if (rackChild instanceof BComponent) {
                                    racksArray.put(rackProp.getName());
                                }
                            }

                            if (racksArray.length() > 0) {
                                rowsObj.put(rowName, racksArray);
                            }
                        }
                    }
                    structureObj.put("rows", rowsObj);
                }
                deviceObj.put("structure", structureObj);
                devicesArray.put(deviceObj);
            }

            response.put("success", true);
            response.put("devices", devicesArray);
            response.put("count", devicesArray.length());
        } catch (Exception e) {
            LOGGER.severe("Error getting all devices: " + e.getMessage());
            response.put("success", false);
            response.put("message", e.getMessage());
        }
        return response;
    }

    // ============ CORE CSV PROCESSING ============

    public JSONObject processCSVContent(String csvContent, String currentUser, boolean isConfirmed,
                                        String delimiter, boolean hasHeader, List<Integer> selectedRows,
                                        boolean overrideExisting) {
        JSONObject response = new JSONObject();

        if (!importLock.tryLock()) {
            String error = "Another import is already in progress. Please wait.";
            LOGGER.warning(error);
            response.put("success", false);
            response.put("fail", true);
            response.put("message", error);
            return response;
        }

        try {
            if (!isImporting.compareAndSet(false, true)) {
                String error = "Import already running";
                LOGGER.warning(error);
                response.put("success", false);
                response.put("fail", true);
                response.put("message", error);
                return response;
            }

            LOGGER.info("Import lock acquired by user: " + currentUser);
            LOGGER.info("Import confirmed flag: " + isConfirmed);
            LOGGER.info("Override existing flag: " + overrideExisting);

            // Refresh cache before processing to get latest network structure
            refreshNetworkCache();

            String[] lines = csvContent.split("\\R");
            if (lines.length == 0) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "Empty CSV file");
                return response;
            }

            int startRow = hasHeader ? 1 : 0;
            if (hasHeader && lines.length > 0) {
                LOGGER.info("Header row detected, skipping: " + lines[0]);
            }

            List<String[]> rowsToProcess = new ArrayList<>();
            List<Integer> dataRowNumbers = new ArrayList<>();
            List<String> skippedRows = new ArrayList<>();
            List<Boolean> isNewRowList = new ArrayList<>();

            if ("\\t".equals(delimiter)) delimiter = "\t";

            // Parse all data rows
            for (int i = startRow; i < lines.length; i++) {
                int fileLineNumber = i + 1;
                String line = lines[i].trim();

                if (line.isEmpty()) {
                    LOGGER.fine("Skipping empty data row " + fileLineNumber);
                    skippedRows.add("Row " + fileLineNumber + ": Empty row skipped");
                    continue;
                }

                String[] values = line.split(delimiter, -1);

                boolean allCellsEmpty = true;
                for (String val : values) {
                    if (val != null && !val.trim().isEmpty()) {
                        allCellsEmpty = false;
                        break;
                    }
                }

                if (allCellsEmpty) {
                    LOGGER.fine("Skipping row with all empty cells at row " + fileLineNumber);
                    skippedRows.add("Row " + fileLineNumber + ": All cells empty, skipped");
                    continue;
                }

                for (int j = 0; j < values.length; j++) {
                    if (values[j] != null) {
                        values[j] = values[j].trim();
                    }
                }

                if (selectedRows != null && !selectedRows.isEmpty()) {
                    if (!selectedRows.contains(fileLineNumber)) {
                        LOGGER.info("Skipping row " + fileLineNumber + " - not selected for override");
                        skippedRows.add("Row " + fileLineNumber + ": Skipped (not selected for override)");
                        continue;
                    }
                }

                String serverHall = values.length > 1 ? values[1].trim() : "";
                String rowValue = values.length > 2 ? values[2].trim() : "";
                String rackNo = values.length > 3 ? values[3].trim() : "";

                // Check if this rack exists in network
                boolean isNew = !validateNetworkPath(serverHall, rowValue, rackNo);
                isNewRowList.add(isNew);

                rowsToProcess.add(values);
                dataRowNumbers.add(fileLineNumber);
            }

            LOGGER.info("Processing " + rowsToProcess.size() + " data rows");

            // Validate ALL rows with network check
            JSONArray errorDetailsArray = new JSONArray();
            Map<Integer, List<String>> rowErrors = new HashMap<>();
            int errorCount = 0;

            for (int idx = 0; idx < rowsToProcess.size(); idx++) {
                String[] row = rowsToProcess.get(idx);
                int fileLineNumber = dataRowNumbers.get(idx);

                CSVValidationResult validationResult = validateRowWithNetworkCheck(row);

                if (!validationResult.isValid()) {
                    errorCount++;
                    List<String> errorsForRow = rowErrors.get(fileLineNumber);
                    if (errorsForRow == null) {
                        errorsForRow = new ArrayList<>();
                        rowErrors.put(fileLineNumber, errorsForRow);
                    }
                    errorsForRow.addAll(validationResult.getErrors());
                    LOGGER.warning("Validation error in data row " + fileLineNumber + ": " +
                            String.join("; ", validationResult.getErrors()));
                }
            }

            if (errorCount > 0) {
                for (Map.Entry<Integer, List<String>> entry : rowErrors.entrySet()) {
                    int rowNum = entry.getKey();
                    List<String> errors = entry.getValue();
                    Set<String> uniqueErrors = new LinkedHashSet<>(errors);
                    String combinedError = String.join("; ", uniqueErrors);
                    errorDetailsArray.put("Row " + rowNum + ": " + combinedError);
                }

                response.put("success", false);
                response.put("fail", true);
                response.put("errors", errorCount);
                response.put("errorDetails", errorDetailsArray);

                // Check if error count is greater than 10
                if (errorCount > 10) {
                    response.put("templateError", true);
                    response.put("message", "⚠️ You are not following the proper template format. Found " + errorCount + " validation errors.\n\n" +
                            "Please contact OEM for assistance with the correct CSV template format.\n\n" +
                            "Common issues:\n" +
                            "• Incorrect column order\n" +
                            "• Missing required fields\n" +
                            "• Invalid data format\n" +
                            "• Server Halls, Rows, or Racks not configured in Niagara Network");

                    LOGGER.warning("CSV import aborted due to " + errorCount + " validation errors. User may not be following the proper template.");
                } else {
                    response.put("message", "Import failed due to " + errorCount + " error(s). No data was added. Please check that Server Halls, Rows, and Racks are configured in Niagara Network.");
                }

                LOGGER.warning("CSV import aborted due to validation errors. No data saved.");
                return response;
            }

            // If validation errors, ABORT and don't update anything
//            if (errorCount > 0) {
//                for (Map.Entry<Integer, List<String>> entry : rowErrors.entrySet()) {
//                    int rowNum = entry.getKey();
//                    List<String> errors = entry.getValue();
//                    Set<String> uniqueErrors = new LinkedHashSet<>(errors);
//                    String combinedError = String.join("; ", uniqueErrors);
//                    errorDetailsArray.put("Row " + rowNum + ": " + combinedError);
//                }
//
//                response.put("success", false);
//                response.put("fail", true);
//                response.put("errors", errorCount);
//                response.put("errorDetails", errorDetailsArray);
//                response.put("message", "Import failed due to " + errorCount + " error(s). No data was added. Please check that Server Halls, Rows, and Racks are configured in Niagara Network.");
//
//                LOGGER.warning("CSV import aborted due to validation errors. No data saved.");
//                return response;
//            }

            // Handle based on overrideExisting flag
            List<String[]> finalRowsToProcess = rowsToProcess;
            List<Integer> finalDataRowNumbers = dataRowNumbers;
            List<String> finalSkippedRows = new ArrayList<>(skippedRows);

            if (!overrideExisting) {
                // Don't override mode: only process new rows
                List<String[]> newRowsOnly = new ArrayList<>();
                List<Integer> newRowNumbers = new ArrayList<>();

                for (int idx = 0; idx < rowsToProcess.size(); idx++) {
                    if (isNewRowList.get(idx)) {
                        newRowsOnly.add(rowsToProcess.get(idx));
                        newRowNumbers.add(dataRowNumbers.get(idx));
                    } else {
                        LOGGER.info("Skipping existing rack at row " + dataRowNumbers.get(idx) + " (override disabled)");
                        finalSkippedRows.add("Row " + dataRowNumbers.get(idx) + ": Skipped (existing rack, override disabled)");
                    }
                }

                if (newRowsOnly.isEmpty()) {
                    response.put("success", true);
                    response.put("message", "No new rows to import. All rows already exist in network.");
                    response.put("created", 0);
                    response.put("updated", 0);
                    response.put("skippedRows", finalSkippedRows.size());
                    return response;
                }

                finalRowsToProcess = newRowsOnly;
                finalDataRowNumbers = newRowNumbers;
                LOGGER.info("Override disabled. Processing " + newRowsOnly.size() + " new rows only.");
            } else {
                LOGGER.info("Override enabled. Will process all " + rowsToProcess.size() + " rows.");
            }

            // Check for existing racks for confirmation
            List<Integer> existingRackRows = new ArrayList<>();
            for (int idx = 0; idx < finalRowsToProcess.size(); idx++) {
                boolean isNew = false;
                for (int origIdx = 0; origIdx < rowsToProcess.size(); origIdx++) {
                    if (finalRowsToProcess.get(idx) == rowsToProcess.get(origIdx)) {
                        isNew = isNewRowList.get(origIdx);
                        break;
                    }
                }
                if (!isNew) {
                    existingRackRows.add(finalDataRowNumbers.get(idx));
                }
            }

            // If there are existing racks AND user hasn't confirmed yet, ask for confirmation
            if (!existingRackRows.isEmpty() && !isConfirmed && overrideExisting) {
                JSONArray existingRacksList = new JSONArray();
                Map<Integer, Integer> rowNumberToIndex = new HashMap<>();
                for (int idx = 0; idx < finalDataRowNumbers.size(); idx++) {
                    rowNumberToIndex.put(finalDataRowNumbers.get(idx), idx);
                }

                for (int rowNum : existingRackRows) {
                    Integer idx = rowNumberToIndex.get(rowNum);
                    if (idx != null) {
                        String[] rowData = finalRowsToProcess.get(idx);
                        String serverHall = rowData[1] != null ? rowData[1].trim() : "";
                        String rowValue = rowData[2] != null ? rowData[2].trim() : "";
                        String rackNo = rowData[3] != null ? rowData[3].trim() : "";

                        JSONObject rackObj = new JSONObject();
                        rackObj.put("rowNumber", rowNum);
                        rackObj.put("serverHall", serverHall);
                        rackObj.put("row", rowValue);
                        rackObj.put("rackNo", rackNo);
                        rackObj.put("displayName", "Row " + rowNum);

                        existingRacksList.put(rackObj);
                    }
                }

                JSONArray existingRowsArray = new JSONArray();
                for (int rowNum : existingRackRows) {
                    existingRowsArray.put(rowNum);
                }

                response.put("success", false);
                response.put("requiresConfirmation", true);
                response.put("existingRows", existingRowsArray);
                response.put("existingRacks", existingRacksList);
                response.put("message", "Some racks already exist in network. Please choose which racks to override.");

                LOGGER.info("Returning confirmation request for " + existingRackRows.size() + " existing racks");
                return response;
            }

            if (!existingRackRows.isEmpty() && isConfirmed) {
                LOGGER.info("User confirmed override for " + existingRackRows.size() + " existing racks. Proceeding.");
            }

            // Proceed with import
            List<CSVRowResult> results = processRowsInBatches(finalRowsToProcess, currentUser);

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

            String status = String.format("Import Completed: %d created, %d updated, 0 errors, %d rows skipped",
                    (successCount - updateCount), updateCount, finalSkippedRows.size());

            response.put("success", true);
            response.put("message", status);
            response.put("created", successCount - updateCount);
            response.put("updated", updateCount);
            response.put("errors", 0);
            response.put("skippedRows", finalSkippedRows.size());

            LOGGER.info("CSV import completed: " + status);
            scheduleSave();

            return response;

        } catch (Exception e) {
            String errorMsg = "Processing error: " + e.getMessage();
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

    // Overloaded methods for backward compatibility
    public JSONObject processCSVContent(String csvContent, String currentUser, boolean isConfirmed,
                                        String delimiter, boolean hasHeader, List<Integer> selectedRows) {
        return processCSVContent(csvContent, currentUser, isConfirmed, delimiter, hasHeader, selectedRows, true);
    }

    public JSONObject processCSVContent(String csvContent, String currentUser, boolean isConfirmed,
                                        String delimiter, boolean hasHeader) {
        return processCSVContent(csvContent, currentUser, isConfirmed, delimiter, hasHeader, null, true);
    }

    // ============ VALIDATION WITH NETWORK CHECK ============

    private CSVValidationResult validateRowWithNetworkCheck(String[] values) {
        CSVValidationResult result = new CSVValidationResult();

        try {
            if (values == null || values.length < 7) {
                result.addError("Invalid column count. Expected 7, got " + (values != null ? values.length : 0));
                result.setValid(false);
                return result;
            }

            String dcName = values[0] != null ? values[0].trim() : "";
            if (dcName.isEmpty()) result.addError("DC Name is empty");

            String serverHall = values[1] != null ? values[1].trim() : "";
            if (serverHall.isEmpty()) {
                result.addError("Server Hall is empty");
            } else {
                // Check if server hall exists in network
                if (!validateServerHall(serverHall)) {
                    result.addError("❌ Server Hall '" + serverHall + "' is NOT configured in Niagara Network. Available server halls: " + getAllServerHallsFromNetwork());
                }
            }

            String rowValue = values[2] != null ? values[2].trim() : "";
            if (rowValue.isEmpty()) {
                result.addError("Row is empty");
            } else if (!serverHall.isEmpty() && validateServerHall(serverHall)) {
                // Check if row exists in network
                if (!validateRow(serverHall, rowValue)) {
                    result.addError("❌ Row '" + rowValue + "' is NOT configured in Server Hall '" + serverHall + "'. Available rows: " + getRowsFromNetwork(serverHall));
                }
            }

            String rackNo = values[3] != null ? values[3].trim() : "";
            if (rackNo.isEmpty()) {
                result.addError("Rack No is empty");
            } else if (!serverHall.isEmpty() && !rowValue.isEmpty() && validateServerHall(serverHall) && validateRow(serverHall, rowValue)) {
                // Check if rack exists in network
                if (!validateRack(serverHall, rowValue, rackNo)) {
                    result.addError("❌ Rack '" + rackNo + "' is NOT configured in Row '" + rowValue + "' of Server Hall '" + serverHall + "'. Available racks: " + getRacksFromNetwork(serverHall, rowValue));
                } else {
                    String rackNoError = validateSlotName(rackNo);
                    if (rackNoError != null) result.addError("Invalid Rack No: " + rackNoError);
                }
            }

            String applicationName = values[4] != null ? values[4].trim() : "";
            if (applicationName.isEmpty()) result.addError("Application Name is empty");

            String aoName = values[5] != null ? values[5].trim() : "";
            if (aoName.isEmpty()) result.addError("AO Name is empty");

            if (values[6] == null || values[6].trim().isEmpty()) {
                result.addError("Rated Power is empty");
            } else {
                try {
                    Double.parseDouble(values[6].trim());
                } catch (NumberFormatException e) {
                    result.addError("Rated Power must be a valid number - '" + values[6] + "'");
                }
            }

            result.setValid(result.getErrors().isEmpty());

        } catch (Exception e) {
            result.addError("Validation error: " + e.getMessage());
            result.setValid(false);
        }

        return result;
    }

    private CSVValidationResult validateRowOnly(String[] values) {
        CSVValidationResult result = new CSVValidationResult();

        try {
            if (values == null || values.length < 7) {
                result.addError("Invalid column count. Expected 7, got " + (values != null ? values.length : 0));
                result.setValid(false);
                return result;
            }

            String dcName = values[0] != null ? values[0].trim() : "";
            if (dcName.isEmpty()) result.addError("DC Name is empty");

            String serverHall = values[1] != null ? values[1].trim() : "";
            if (serverHall.isEmpty()) result.addError("Server Hall is empty");

            String rowValue = values[2] != null ? values[2].trim() : "";
            if (rowValue.isEmpty()) result.addError("Row is empty");

            String rackNo = values[3] != null ? values[3].trim() : "";
            if (rackNo.isEmpty()) {
                result.addError("Rack No is empty");
            } else {
                String rackNoError = validateSlotName(rackNo);
                if (rackNoError != null) result.addError("Invalid Rack No: " + rackNoError);
            }

            String applicationName = values[4] != null ? values[4].trim() : "";
            if (applicationName.isEmpty()) result.addError("Application Name is empty");

            String aoName = values[5] != null ? values[5].trim() : "";
            if (aoName.isEmpty()) result.addError("AO Name is empty");

            if (values[6] == null || values[6].trim().isEmpty()) {
                result.addError("Rated Power is empty");
            } else {
                try {
                    Double.parseDouble(values[6].trim());
                } catch (NumberFormatException e) {
                    result.addError("Rated Power must be a valid number - '" + values[6] + "'");
                }
            }

            result.setValid(result.getErrors().isEmpty());

        } catch (Exception e) {
            result.addError("Validation error: " + e.getMessage());
            result.setValid(false);
        }

        return result;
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

    // ============ BATCH PROCESSING ============

    private List<CSVRowResult> processRowsInBatches(List<String[]> rows, String userName) {
        List<CSVRowResult> results = new ArrayList<>();
        int batchSize = Math.min(100, MAX_BATCH_SIZE);
        int totalRows = rows.size();
        int processed = 0;
        int saveCounter = 0;

        while (processed < totalRows) {
            int endIndex = Math.min(processed + batchSize, totalRows);
            List<String[]> batch = rows.subList(processed, endIndex);

            long startTime = System.currentTimeMillis();

            for (String[] row : batch) {
                try {
                    CSVRowResult result = processSingleRow(row, userName);
                    results.add(result);
                } catch (Exception e) {
                    LOGGER.warning("Error processing row: " + e.getMessage());
                    results.add(new CSVRowResult(false, e.getMessage()));
                }
            }

            long processingTime = System.currentTimeMillis() - startTime;
            LOGGER.info("Processed batch " + (processed/batchSize + 1) + ": " + batch.size() +
                    " rows in " + processingTime + "ms");

            saveCounter++;
            if (saveCounter % 5 == 0) {
                LOGGER.info("Batch save checkpoint reached, scheduling save");
                scheduleSave();
            }

            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }

            processed = endIndex;
        }

        return results;
    }

    private CSVRowResult processSingleRow(String[] values, String userName) {
        CSVRowResult result = new CSVRowResult();
        List<String> validationErrors = new ArrayList<>();

        try {
            if (values == null || values.length < 7) {
                result.setSuccess(false);
                result.setMessage("Invalid column count. Expected 7, got " + (values != null ? values.length : 0));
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

            if (values[6] == null || values[6].trim().isEmpty()) {
                validationErrors.add("Rated Power is empty");
            } else {
                try {
                    Double.parseDouble(values[6].trim());
                } catch (NumberFormatException e) {
                    validationErrors.add("Rated Power must be a valid number - '" + values[6] + "'");
                }
            }

            if (!validationErrors.isEmpty()) {
                result.setSuccess(false);
                result.setMessage(String.join("; ", validationErrors));
                result.setErrors(validationErrors);
                return result;
            }

            // Get or create container based on server hall
            BComponent container = getOrCreateHallFolder(serverHall);
            if (container == null) {
                result.setSuccess(false);
                result.setMessage("Target container not found for hall: " + serverHall);
                return result;
            }

            String rackId = createRackId(dcName, serverHall, rowValue, rackNo);

            BDcRack rack = (BDcRack) container.get(rackId);
            boolean isNew = (rack == null);

            if (isNew) {
                rack = new BDcRack();
                String slotName = resolveSlotNameConflict(rackId, container);
                container.add(slotName, rack);
                result.setAction("CREATE");
            } else {
                result.setAction("UPDATE");
            }

            rack.initFromCSV(values, userName, null);
            rack.recordHistoryIfEnabled();
            result.setSuccess(true);
            result.setRackId(rackId);
            result.setMessage((isNew ? "Created" : "Updated") + " rack: " + rackId +
                    " in folder: RackData_" + sanitizeSlotName(serverHall));

        } catch (Exception e) {
            result.setSuccess(false);
            result.setMessage("Error: " + e.getMessage());
            LOGGER.warning("Error processing row: " + e.getMessage());
        }

        return result;
    }

    // ============ CONTAINER MANAGEMENT ============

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

            String hallNumber = extractHallNumber(serverHall);
            String folderName = "RackData_SH" + hallNumber;

            BFolder hallFolder = (BFolder) drivers.get(folderName);

            if (hallFolder == null) {
                LOGGER.info("Creating folder for server hall: " + serverHall + " as " + folderName + " under Drivers/");
                hallFolder = new BFolder();
                drivers.add(folderName, hallFolder);
                LOGGER.info("✅ Created folder: Drivers/" + folderName);
                scheduleSave();
            }

            return hallFolder;

        } catch (Exception e) {
            LOGGER.severe("Error creating hall folder: " + e.getMessage());
            return null;
        }
    }

    private String extractHallNumber(String serverHall) {
        if (serverHall == null) return "";
        String number = serverHall.replaceAll("[^0-9]", "");
        if (!number.isEmpty()) {
            return number;
        }
        return sanitizeSlotName(serverHall);
    }

    private String resolveSlotNameConflict(String baseName, BComponent parent) {
        String validName = sanitizeSlotName(baseName);
        if (parent.get(validName) == null) {
            return validName;
        }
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

    String createRackId(String dcName, String serverHall, String row, String rackNo) {
        if (dcName == null || dcName.trim().isEmpty()) {
            dcName = "UnknownDC";
        }
        if (serverHall == null || serverHall.trim().isEmpty()) {
            serverHall = "UnknownHall";
        }
        if (row == null || row.trim().isEmpty()) {
            row = "UnknownRow";
        }
        if (rackNo == null || rackNo.trim().isEmpty()) {
            rackNo = "UnknownRack";
        }

        String cleanRow = sanitizeSlotName(row);
        String cleanRack = sanitizeSlotName(rackNo);
        String rackId = cleanRow + "_" + cleanRack;

        if (rackId.length() > MAX_NAME_LENGTH) {
            int halfLength = MAX_NAME_LENGTH / 2;
            if (cleanRow.length() > halfLength && cleanRack.length() > halfLength) {
                rackId = cleanRow.substring(0, halfLength) + "_" + cleanRack.substring(0, halfLength);
            } else if (cleanRow.length() > MAX_NAME_LENGTH - 3) {
                rackId = cleanRow.substring(0, MAX_NAME_LENGTH - cleanRack.length() - 1) + "_" + cleanRack;
            } else {
                rackId = cleanRow + "_" + cleanRack.substring(0, MAX_NAME_LENGTH - cleanRow.length() - 1);
            }
        }

        LOGGER.fine("Created rack ID: " + rackId);
        return rackId;
    }

    // ============ QUERY METHODS ============

    public Set<String> getAllServerHalls() {
        return getAllServerHallsFromNetwork();
    }

    public List<BDcRack> getAllRacks() {
        List<BDcRack> racks = new ArrayList<>();
        try {
            BOrd driversOrd = BOrd.make("station:|slot:/Drivers");
            BComponent drivers = (BComponent) driversOrd.get();

            if (drivers != null) {
                for (Property prop : drivers.getProperties()) {
                    Object child = drivers.get(prop);
                    if (child instanceof BFolder) {
                        BFolder folder = (BFolder) child;
                        String folderName = prop.getName();
                        if (folderName.startsWith("RackData_SH")) {
                            for (Property folderProp : folder.getProperties()) {
                                Object folderChild = folder.get(folderProp);
                                if (folderChild instanceof BDcRack) {
                                    racks.add((BDcRack) folderChild);
                                }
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
        } catch (Exception e) {
            LOGGER.severe("Error getting data centers: " + e.getMessage());
        }
        return dataCenters;
    }

    public Set<String> getRows(String dcName, String serverHall) {
        return getRowsFromNetwork(serverHall);
    }

    public List<BDcRack> getRacks(String dcName, String serverHall, String row) {
        List<BDcRack> racks = new ArrayList<>();
        try {
            BComponent hallFolder = getOrCreateHallFolder(serverHall);
            if (hallFolder != null) {
                for (Property prop : hallFolder.getProperties()) {
                    Object child = hallFolder.get(prop);
                    if (child instanceof BDcRack) {
                        BDcRack rack = (BDcRack) child;
                        if (dcName.equals(rack.getDcName()) && row.equals(rack.getRow())) {
                            racks.add(rack);
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.severe("Error getting racks: " + e.getMessage());
        }
        return racks;
    }

    public BDcRack getRackByRackNo(String rackNo) {
        try {
            List<BDcRack> allRacks = getAllRacks();
            for (BDcRack rack : allRacks) {
                if (rack.getRackNo().equals(rackNo)) {
                    return rack;
                }
            }
        } catch (Exception e) {
            LOGGER.warning("Error getting rack by rack no: " + e.getMessage());
        }
        return null;
    }

    public JSONObject addRackManually(String[] rackData, String userName, String notes) {
        JSONObject response = new JSONObject();

        try {
            // First validate against network
            String serverHall = rackData[1];
            String row = rackData[2];
            String rackNo = rackData[3];

            // Refresh cache before validation
            refreshNetworkCache();

            // Check if server hall exists in network
            if (!validateServerHall(serverHall)) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "❌ Server Hall '" + serverHall + "' is NOT configured. Available server halls: " + getAllServerHallsFromNetwork());
                return response;
            }

            // Check if row exists in network
            if (!validateRow(serverHall, row)) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "❌ Row '" + row + "' is NOT configured in Server Hall '" + serverHall + "'. Available rows: " + getRowsFromNetwork(serverHall));
                return response;
            }

            // Check if rack exists in network
            if (!validateRack(serverHall, row, rackNo)) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "❌ Rack '" + rackNo + "' is NOT configured in Row '" + row + "' of Server Hall '" + serverHall + "'. Available racks: " + getRacksFromNetwork(serverHall, row));
                return response;
            }

            // Validate rack data - expecting 7 fields
            if (rackData == null || rackData.length < 7) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "Invalid rack data. Expected 7 fields.");
                return response;
            }

            String dcName = rackData[0];

            // Get folder for this server hall
            BComponent hallFolder = getOrCreateHallFolder(serverHall);
            if (hallFolder == null) {
                response.put("success", false);
                response.put("fail", true);
                response.put("message", "Could not create folder for server hall: " + serverHall);
                return response;
            }

            // Create rack ID
            String rackId = createRackId(dcName, serverHall, row, rackNo);

            // Check if rack already exists
            BDcRack existingRack = (BDcRack) hallFolder.get(rackId);
            BDcRack rack;
            boolean isNew;

            if (existingRack != null) {
                rack = existingRack;
                isNew = false;
                LOGGER.info("Updating existing rack: " + rackId);
            } else {
                rack = new BDcRack();
                String slotName = resolveSlotNameConflict(rackId, hallFolder);
                hallFolder.add(slotName, rack);
                isNew = true;
                LOGGER.info("Created new rack: " + rackId);
            }

            // Update rack data
            rack.initFromCSV(rackData, userName, notes);
            rack.recordHistoryIfEnabled();
            LOGGER.info("Rack " + (isNew ? "created" : "updated") + ": " + rackId + " by user: " + userName);

            response.put("success", true);
            response.put("message", isNew ? "Rack created successfully" : "Rack updated successfully");
            response.put("isNew", isNew);
            response.put("folder", "RackData_" + sanitizeSlotName(serverHall));

            scheduleSave();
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

    public void manualSave() {
        LOGGER.info("Manual save triggered");
        forceStationSave();
    }

    public void shutdown() {
        LOGGER.info("Shutting down PDURackService, performing final save");
        forceStationSave();
        if (saveTimer != null) {
            saveTimer.cancel();
            saveTimer = null;
        }
    }

    // ============ INNER CLASSES ============

    public static class CSVValidationResult {
        private boolean valid = false;
        private List<String> errors = new ArrayList<>();
        private List<String> warnings = new ArrayList<>();
        private Set<String> processedRackIds = new HashSet<>();

        public boolean isValid() { return valid; }
        public void setValid(boolean valid) { this.valid = valid; }
        public List<String> getErrors() { return errors; }
        public void addError(String error) { errors.add(error); }
        public List<String> getWarnings() { return warnings; }
        public void addWarning(String warning) { warnings.add(warning); }
        public Set<String> getProcessedRackIds() { return processedRackIds; }
        public void addProcessedRackId(String rackId) { processedRackIds.add(rackId); }
    }

    public static class CSVRowResult {
        private boolean success;
        private String message;
        private String rackId;
        private String action;
        private List<String> errors = new ArrayList<>();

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
    }
}