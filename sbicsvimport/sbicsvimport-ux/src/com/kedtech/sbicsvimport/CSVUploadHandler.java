package com.kedtech.sbicsvimport;

import com.tridium.json.JSONArray;
import com.tridium.json.JSONObject;

import javax.baja.naming.BOrd;
import javax.baja.sys.*;
import javax.baja.user.BUser;
import javax.baja.user.BUserService;
import javax.baja.util.BFolder;
import javax.servlet.ServletException;
import javax.servlet.http.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.logging.Logger;
import org.owasp.encoder.Encode;

public class CSVUploadHandler extends HttpServlet {

    private static final Logger LOGGER = Logger.getLogger("pdu-csv-upload-handler");
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    // Direct reference to the service layer
    private static PDURackService rackService = null;

    @Override
    public void init() throws ServletException {
        super.init();
        LOGGER.info("CSVUploadHandler for PDU Rack initialized at /sbicsvimport/csv/upload/*");

        if (rackService == null) {
            rackService = new PDURackService();
        }
    }

    /**
     * Get the current authenticated user
     */
    private BUser getCurrentUser() {
        try {
            return BUser.getCurrentAuthenticatedUser();
        } catch (Exception e) {
            LOGGER.warning("Could not get current user: " + e.getMessage());
            return null;
        }
    }

    /**
     * Check if current user is admin
     */
    private boolean isAdminUser() {
        BUser user = getCurrentUser();
        if (user == null) return false;

        String username = user.getUsername();
        // Check if username is "admin" (case insensitive)
        return "admin".equalsIgnoreCase(username);
    }

    /**
     * Get current username
     */
    private String getCurrentUsername() {
        BUser user = getCurrentUser();
        return user != null ? user.getUsername() : "unknown";
    }

    /**
     * Get user's language preference
     */
    private String getUserLanguage(HttpServletRequest req) {
        BUser user = getCurrentUser();
        if (user != null) {
            // You can add logic here to get user's preferred language from user profile
            // For now, use request locale
            return req.getLocale().toLanguageTag();
        }
        return req.getLocale().toLanguageTag();
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        String path = req.getPathInfo();
        LOGGER.info("GET request - Path: " + path + ", Query: " + req.getQueryString());

        // Get current user information
        BUser user = getCurrentUser();
        String userName = user != null ? user.getUsername() : "unknown";
        String lang = getUserLanguage(req);

        // Handle different paths
        if (path == null || path.equals("/") || path.equals("")) {
            // Check if user is authenticated
            if (user == null) {
                // Not logged in, show login required page
                sendLoginRequired(resp);
                return;
            }

            // Check if user is admin
            if (!isAdminUser()) {
                // User is logged in but not admin
                sendAccessDenied(resp, userName);
                return;
            }

            // Admin user - serve the form page
            serveFormPage(req, resp, userName, lang);
            return;
        }

        if (path.startsWith("/")) {
            path = path.substring(1);
        }

        // Handle form.html specifically
        if (path.equals("form.html")) {
            // Check if user is authenticated
            if (user == null) {
                // Not logged in, show login required page
                sendLoginRequired(resp);
                return;
            }

            // Check if user is admin
            if (!isAdminUser()) {
                // User is logged in but not admin
                sendAccessDenied(resp, userName);
                return;
            }

            // Admin user - serve the form page
            serveFormPage(req, resp, userName, lang);
            return;
        }

        // API endpoints - require authentication
        if (path.equals("getServerHalls") || path.equals("getAllRacks") ||
                path.equals("getDataCenters") || path.equals("getRows") ||
                path.equals("getRacks") || path.equals("getPDURack") ||
                path.equals("getExistingNetworkData") || path.equals("status")) {

            // Check if user is authenticated
            if (user == null) {
                sendJsonError(resp, "Authentication required", 401);
                return;
            }

            // For API endpoints, we allow any authenticated user to read data
            handleApiRequest(path, req, resp);
            return;
        }

        // Unknown path
        resp.sendError(404, "Unknown endpoint: " + path);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        LOGGER.info("=== PDU SERVLET DO POST START ===");

        resp.setContentType("application/json;charset=UTF-8");
        resp.setCharacterEncoding("UTF-8");
        enableCors(resp);

        PrintWriter out = resp.getWriter();
        JSONObject response = new JSONObject();

        try {
            if ("OPTIONS".equalsIgnoreCase(req.getMethod())) {
                resp.setStatus(HttpServletResponse.SC_OK);
                return;
            }

            // Get current user
            BUser user = getCurrentUser();

            // Check if user is authenticated for all POST actions
            if (user == null) {
                response.put("fail", true);
                response.put("message", "Authentication required");
                response.put("loginRequired", true);
                out.write(response.toString());
                return;
            }

            // Check if user is admin for write operations
            if (!isAdminUser()) {
                response.put("fail", true);
                response.put("message", "Access denied. Admin privileges required for import operations.");
                response.put("accessDenied", true);
                out.write(response.toString());
                return;
            }

            // Get action from parameter
            String action = req.getParameter("action");
            LOGGER.info("Action parameter received: '" + action + "' by admin user: " + user.getUsername());

            if (action == null) {
                response.put("fail", true);
                response.put("message", "No action parameter provided");
                out.write(response.toString());
                return;
            }

            // Process actions - only admin users can reach here
            if ("importPDUCSV".equals(action)) {
                handlePDUCSVImport(req, response, user);
            } else if ("addRackManually".equals(action)) {
                handleAddRackManually(req, response, user);
            } else {
                response.put("fail", true);
                response.put("message", "Unknown action: " + action);
            }

            out.write(response.toString());

        } catch (Exception e) {
            LOGGER.severe("Error in doPost: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Server Error: " + e.getMessage());
            out.write(response.toString());
        } finally {
            out.close();
            LOGGER.info("=== PDU SERVLET DO POST END ===");
        }
    }

    @Override
    protected void doOptions(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        enableCors(resp);
        resp.setStatus(HttpServletResponse.SC_OK);
    }

    private void enableCors(HttpServletResponse resp) {
        resp.setHeader("Access-Control-Allow-Origin", "*");
        resp.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        resp.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
        resp.setHeader("Access-Control-Max-Age", "86400");
        resp.setHeader("Access-Control-Allow-Credentials", "true");
    }

    private void sendJsonError(HttpServletResponse resp, String message, int status) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json;charset=UTF-8");
        PrintWriter out = resp.getWriter();
        JSONObject error = new JSONObject();
        error.put("fail", true);
        error.put("message", message);
        error.put("status", status);
        out.write(error.toString());
    }

    private void sendLoginRequired(HttpServletResponse resp) throws IOException {
        resp.setContentType("text/html;charset=UTF-8");
        PrintWriter out = resp.getWriter();

        out.println("<!DOCTYPE html>");
        out.println("<html>");
        out.println("<head>");
        out.println("    <title>Login Required</title>");
        out.println("    <meta http-equiv=\"refresh\" content=\"3;url=/login?redirectUrl=/module/sbicsvimport/rc/form.html\">");
        out.println("    <style>");
        out.println("        body { font-family: Arial, sans-serif; text-align: center; padding: 50px; background-color: #f8f9fa; }");
        out.println("        .message { color: #856404; background-color: #fff3cd; border: 1px solid #ffeeba; padding: 20px; border-radius: 5px; max-width: 500px; margin: 0 auto; }");
        out.println("        h2 { color: #856404; }");
        out.println("        a { color: #533f03; }");
        out.println("    </style>");
        out.println("</head>");
        out.println("<body>");
        out.println("    <div class=\"message\">");
        out.println("        <h2>🔒 Login Required</h2>");
        out.println("        <p>You need to be logged in as an administrator to access this page.</p>");
        out.println("        <p>Redirecting to login page...</p>");
        out.println("        <p><a href=\"/login?redirectUrl=/module/sbicsvimport/rc/form.html\">Click here if you are not redirected</a></p>");
        out.println("    </div>");
        out.println("</body>");
        out.println("</html>");
    }

    private void sendAccessDenied(HttpServletResponse resp, String username) throws IOException {
        resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
        resp.setContentType("text/html;charset=UTF-8");
        PrintWriter out = resp.getWriter();

        out.println("<!DOCTYPE html>");
        out.println("<html>");
        out.println("<head>");
        out.println("    <title>Access Denied</title>");
        out.println("    <style>");
        out.println("        body { font-family: Arial, sans-serif; text-align: center; padding: 50px; background-color: #f8f9fa; }");
        out.println("        .error { color: #721c24; background-color: #f8d7da; border: 1px solid #f5c6cb; padding: 20px; border-radius: 5px; max-width: 500px; margin: 0 auto; }");
        out.println("        .username { font-weight: bold; color: #dc3545; }");
        out.println("        h2 { color: #721c24; }");
        out.println("        .logout-btn { background: #dc3545; color: white; border: none; padding: 10px 20px; border-radius: 5px; cursor: pointer; font-size: 16px; margin-top: 20px; }");
        out.println("        .logout-btn:hover { background: #c82333; }");
        out.println("    </style>");
        out.println("</head>");
        out.println("<body>");
        out.println("    <div class=\"error\">");
        out.println("        <h2>⛔ Access Denied</h2>");
        out.println("        <p>Sorry <span class=\"username\">" + Encode.forHtml(username) + "</span>, you do not have permission to access this page.</p>");
        out.println("        <p>This page is only accessible to <strong>admin</strong> users.</p>");
        out.println("        <button class=\"logout-btn\" onclick=\"window.location.href='/logout?redirectUrl=/login'\">Logout and try another account</button>");
        out.println("    </div>");
        out.println("</body>");
        out.println("</html>");
    }

    private void handleApiRequest(String path, HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setContentType("application/json;charset=UTF-8");
        PrintWriter out = resp.getWriter();
        JSONObject response = new JSONObject();

        try {
            if (path.equals("getServerHalls")) {
                getServerHalls(response);
            } else if (path.equals("getAllRacks")) {
                getAllRacks(response);
            } else if (path.equals("getDataCenters")) {
                getDataCenters(response);
            } else if (path.equals("getRows")) {
                String dcName = req.getParameter("dcName");
                String serverHall = req.getParameter("serverHall");
                getRows(response, dcName, serverHall);
            } else if (path.equals("getRacks")) {
                String dcName = req.getParameter("dcName");
                String serverHall = req.getParameter("serverHall");
                String row = req.getParameter("row");
                getRacks(response, dcName, serverHall, row);
            } else if (path.equals("getPDURack")) {
                String rackNo = req.getParameter("rackNo");
                getPDURack(response, rackNo);
            } else if (path.equals("getExistingNetworkData")) {
                getExistingNetworkData(response);
            } else if (path.equals("status")) {
                doStatusCheck(response);
            }

            out.write(response.toString());

        } catch (Exception e) {
            LOGGER.severe("Error in API: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Error: " + e.getMessage());
            out.write(response.toString());
        }
    }

    private void getExistingNetworkData(JSONObject response) {
        try {
            if (rackService == null) {
                rackService = new PDURackService();
            }

            JSONObject networkData = rackService.getExistingDataFromNetwork();
            for (String key : networkData.keySet()) {
                response.put(key, networkData.get(key));
            }
        } catch (Exception e) {
            LOGGER.severe("Error getting existing network data: " + e.getMessage());
            response.put("success", false);
            response.put("message", e.getMessage());
        }
    }

    private void serveFormPage(HttpServletRequest req, HttpServletResponse resp, String username, String lang) throws IOException {
        resp.setContentType("text/html;charset=UTF-8");
        PrintWriter out = resp.getWriter();

        // Try to read the form.html file from the web directory
        InputStream inputStream = getClass().getResourceAsStream("/web/form.html");

        if (inputStream == null) {
            inputStream = getClass().getResourceAsStream("/rc/form.html");
        }

        if (inputStream == null) {
            LOGGER.warning("form.html not found in resources, using inline fallback");
            serveFormPageInline(req, resp, username, lang);
            return;
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.replace("${username}", Encode.forHtml(username));
                line = line.replace("${lang}", Encode.forHtml(lang));
                line = line.replace("${timestamp}", String.valueOf(System.currentTimeMillis()));
                out.println(line);
            }
        }
    }

    private void serveFormPageInline(HttpServletRequest req, HttpServletResponse resp, String username, String lang) throws IOException {
        PrintWriter out = resp.getWriter();
        out.println("<!DOCTYPE html>");
        out.println("<html lang=\"" + Encode.forHtml(lang) + "\">");
        out.println("<head>");
        out.println("    <meta charset=\"utf-8\" />");
        out.println("    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />");
        out.println("    <title>SBI DC Data Input - Admin Panel</title>");
        out.println("    <link href=\"/module/sbicsvimport/rc/Public/css/sb-admin-2.min.css\" rel=\"stylesheet\" />");
        out.println("    <link href=\"/module/sbicsvimport/rc/Public/css/font-awesome.min.css\" rel=\"stylesheet\" />");
        out.println("    <style>");
        out.println("        body { background: #f8f9fc; }");
        out.println("        .user-info { position: fixed; top: 20px; right: 20px; background: rgba(0,0,0,0.8); color: white; padding: 10px 20px; border-radius: 30px; display: flex; align-items: center; gap: 15px; z-index: 9999; box-shadow: 0 2px 10px rgba(0,0,0,0.1); }");
        out.println("        .user-name { color: #4CAF50; font-weight: bold; }");
        out.println("        .admin-badge { background: #ffc107; color: #000; padding: 3px 10px; border-radius: 20px; font-size: 12px; font-weight: bold; margin-left: 10px; }");
        out.println("        .logout-btn { background: #dc3545; color: white; border: none; padding: 6px 15px; border-radius: 20px; cursor: pointer; font-size: 14px; transition: background 0.3s; }");
        out.println("        .logout-btn:hover { background: #c82333; }");
        out.println("        .container { max-width: 1200px; margin: 80px auto 20px; padding: 20px; }");
        out.println("        .welcome-card { background: white; border-radius: 10px; padding: 30px; box-shadow: 0 0.15rem 1.75rem 0 rgba(58,59,69,0.15); }");
        out.println("        .welcome-title { color: #4e73df; font-size: 24px; margin-bottom: 20px; }");
        out.println("    </style>");
        out.println("</head>");
        out.println("<body>");
        out.println("    <div class=\"user-info\">");
        out.println("        <div>");
        out.println("            <span>👤 <span class=\"user-name\">" + Encode.forHtml(username) + "</span></span>");
        out.println("            <span class=\"admin-badge\">ADMIN</span>");
        out.println("        </div>");
        out.println("        <span>🌐 " + Encode.forHtml(lang) + "</span>");
        out.println("        <button class=\"logout-btn\" onclick=\"window.location.href='/logout?redirectUrl=/module/sbicsvimport/rc/form.html'\">");
        out.println("            <i class=\"fa fa-sign-out\"></i> Logout");
        out.println("        </button>");
        out.println("    </div>");
        out.println("    <div class=\"container\">");
        out.println("        <div class=\"welcome-card\">");
        out.println("            <h1 class=\"welcome-title\">Welcome, " + Encode.forHtml(username) + "!</h1>");
        out.println("            <p>You have successfully accessed the admin panel.</p>");
        out.println("            <p>Language: " + Encode.forHtml(lang) + "</p>");
        out.println("            <hr>");
        out.println("            <h3>Available Options:</h3>");
        out.println("            <ul>");
        out.println("                <li>📤 CSV Import - Upload PDU rack data via CSV</li>");
        out.println("                <li>➕ Manual Add - Add single rack manually</li>");
        out.println("                <li>📊 View Data - Browse existing rack data</li>");
        out.println("            </ul>");
        out.println("            <p class=\"text-muted\">Complete form.html should be placed in /module/sbicsvimport/rc/form.html</p>");
        out.println("        </div>");
        out.println("    </div>");
        out.println("</body>");
        out.println("</html>");
    }

    private void doStatusCheck(JSONObject response) {
        try {
            response.put("success", true);
            response.put("message", "PDU Servlet is running");
            response.put("timestamp", new Date().toString());
            response.put("serviceAvailable", rackService != null);
            response.put("authenticated", getCurrentUser() != null);
            response.put("isAdmin", isAdminUser());
        } catch (Exception e) {
            response.put("fail", true);
            response.put("message", "Status check failed: " + e.getMessage());
        }
    }

    // ============ GET METHODS ============

    private void getServerHalls(JSONObject response) {
        try {
            LOGGER.info("Getting all server halls");

            if (rackService == null) {
                rackService = new PDURackService();
            }

            JSONArray hallsArray = new JSONArray();
            Set<String> serverHalls = rackService.getAllServerHallsFromNetwork();

            for (String hall : serverHalls) {
                JSONObject hallObj = new JSONObject();
                hallObj.put("name", hall);
                hallObj.put("value", hall);
                hallObj.put("path", "RackData_SH" + hall);
                hallsArray.put(hallObj);
            }

            LOGGER.info("Found " + serverHalls.size() + " server halls");
            response.put("success", true);
            response.put("halls", hallsArray);

        } catch (Exception e) {
            LOGGER.severe("Error in getServerHalls: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Error getting server halls: " + e.getMessage());
            response.put("halls", new JSONArray());
        }
    }

    private void getAllRacks(JSONObject response) {
        try {
            LOGGER.info("Getting all racks");

            if (rackService == null) {
                rackService = new PDURackService();
            }

            JSONArray racksArray = new JSONArray();
            List<BDcRack> racks = rackService.getAllRacks();

            for (BDcRack rack : racks) {
                JSONObject rackObj = new JSONObject();
                rackObj.put("dcName", rack.getDcName());
                rackObj.put("serverHall", rack.getServerHall());
                rackObj.put("row", rack.getRow());
                rackObj.put("rackNo", rack.getRackNo());
                rackObj.put("applicationName", rack.getApplicationName());
                rackObj.put("aoName", rack.getAoName());
                rackObj.put("ratedPower", rack.getRatedPower());
                rackObj.put("lastUpdated", DATE_FORMAT.format(rack.getLastUpdated().getMillis()));
                rackObj.put("updatedBy", rack.getUpdatedBy());
                racksArray.put(rackObj);
            }

            response.put("success", true);
            response.put("racks", racksArray);
            response.put("count", racksArray.length());

        } catch (Exception e) {
            LOGGER.severe("Error in getAllRacks: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Error getting racks: " + e.getMessage());
            response.put("racks", new JSONArray());
        }
    }

    private void getDataCenters(JSONObject response) {
        try {
            if (rackService == null) {
                rackService = new PDURackService();
            }

            JSONArray dcArray = new JSONArray();
            Set<String> dataCenters = rackService.getAllDataCenters();

            for (String dc : dataCenters) {
                dcArray.put(dc);
            }

            response.put("success", true);
            response.put("dataCenters", dcArray);

        } catch (Exception e) {
            LOGGER.severe("Error in getDataCenters: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Error getting data centers: " + e.getMessage());
            response.put("dataCenters", new JSONArray());
        }
    }

    private void getRows(JSONObject response, String dcName, String serverHall) {
        try {
            LOGGER.info("Getting rows for DC: " + dcName + ", Hall: " + serverHall);

            if (rackService == null) {
                rackService = new PDURackService();
            }

            // Return array of strings instead of objects
            JSONArray rowsArray = new JSONArray();

            if (dcName != null && serverHall != null) {
                Set<String> rows = rackService.getRowsFromNetwork(serverHall);

                // FIX: Add as strings directly, not as objects
                for (String row : rows) {
                    rowsArray.put(row);  // Direct string value
                }
            }

            LOGGER.info("Found " + rowsArray.length() + " rows");
            response.put("success", true);
            response.put("rows", rowsArray);

        } catch (Exception e) {
            LOGGER.severe("Error in getRows: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Error getting rows: " + e.getMessage());
            response.put("rows", new JSONArray());
        }
    }

    private void getRacks(JSONObject response, String dcName, String serverHall, String row) {
        try {
            LOGGER.info("Getting racks for DC: " + dcName + ", Hall: " + serverHall + ", Row: " + row);

            if (rackService == null) {
                rackService = new PDURackService();
            }

            // Return array of strings instead of objects
            JSONArray racksArray = new JSONArray();

            if (dcName != null && serverHall != null && row != null) {
                Set<String> racks = rackService.getRacksFromNetwork(serverHall, row);

                // FIX: Add as strings directly, not as objects
                for (String rack : racks) {
                    racksArray.put(rack);  // Direct string value
                }
            }

            LOGGER.info("Found " + racksArray.length() + " racks");
            response.put("success", true);
            response.put("racks", racksArray);

        } catch (Exception e) {
            LOGGER.severe("Error in getRacks: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Error getting racks: " + e.getMessage());
            response.put("racks", new JSONArray());
        }
    }

    private void getPDURack(JSONObject response, String rackNo) {
        try {
            LOGGER.info("Getting PDU rack data for rackNo: " + rackNo);

            if (rackService == null) {
                rackService = new PDURackService();
            }

            BDcRack rack = rackService.getRackByRackNo(rackNo);

            if (rack != null) {
                response.put("success", true);
                response.put("dcName", rack.getDcName());
                response.put("serverHall", rack.getServerHall());
                response.put("row", rack.getRow());
                response.put("rackNo", rack.getRackNo());
                response.put("applicationName", rack.getApplicationName());
                response.put("aoName", rack.getAoName());
                response.put("ratedPower", rack.getRatedPower());
                response.put("lastUpdated", rack.getLastUpdated().toString());
                response.put("updatedBy", rack.getUpdatedBy());
                return;
            }

            response.put("success", false);
            response.put("message", "Rack not found: " + rackNo);

        } catch (Exception e) {
            LOGGER.severe("Error in getPDURack: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Error getting rack data: " + e.getMessage());
        }
    }

    // ============ POST HANDLER METHODS ============

    private void handlePDUCSVImport(HttpServletRequest req, JSONObject response, BUser user) {
        String csvContent = req.getParameter("csvContent");
        String delimiter = req.getParameter("delimiter");
        String hasHeader = req.getParameter("hasHeader");
        String confirmed = req.getParameter("confirmed");
        String selectedRowsParam = req.getParameter("selectedRows");
        String overrideMode = req.getParameter("overrideMode");  // New parameter for "Don't Override" option

        LOGGER.info("CSV Import by admin user: " + user.getUsername());

        try {
            if (rackService == null) {
                rackService = new PDURackService();
            }

            if (csvContent == null || csvContent.trim().isEmpty()) {
                response.put("fail", true);
                response.put("message", "CSV content is empty");
                return;
            }

            String currentUser = user.getUsername();
            boolean isConfirmed = "true".equals(confirmed);
            boolean overrideExisting = !"false".equals(overrideMode); // Default to true if not specified

            // Parse selected rows
            List<Integer> selectedRows = null;
            if (selectedRowsParam != null && !selectedRowsParam.isEmpty()) {
                try {
                    JSONArray selectedArray = new JSONArray(selectedRowsParam);
                    selectedRows = new ArrayList<>();
                    for (int i = 0; i < selectedArray.length(); i++) {
                        selectedRows.add(selectedArray.getInt(i));
                    }
                    LOGGER.info("Selected rows for override: " + selectedRows);
                } catch (Exception e) {
                    LOGGER.warning("Error parsing selectedRows: " + e.getMessage());
                }
            }

            JSONObject importResult = rackService.processCSVContent(
                    csvContent,
                    currentUser,
                    isConfirmed,
                    delimiter != null ? delimiter : ",",
                    hasHeader != null ? Boolean.parseBoolean(hasHeader) : true,
                    selectedRows,
                    overrideExisting  // Pass the override mode
            );

            for (String key : importResult.keySet()) {
                response.put(key, importResult.get(key));
            }

            LOGGER.info("CSV import completed");

        } catch (Exception e) {
            LOGGER.severe("Error in CSV import: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Import failed: " + e.getMessage());
        }
    }

    private void handleAddRackManually(HttpServletRequest req, JSONObject response, BUser user) {
        try {
            String dcName = req.getParameter("dcName");
            String serverHall = req.getParameter("serverHall");
            String row = req.getParameter("row");
            String rackNo = req.getParameter("rackNo");
            String applicationName = req.getParameter("applicationName");
            String aoName = req.getParameter("aoName");
            String ratedPower = req.getParameter("ratedPower");

            LOGGER.info("Manual rack addition by admin user: " + user.getUsername());

            // Validate required fields
            if (dcName == null || dcName.trim().isEmpty()) {
                response.put("fail", true);
                response.put("message", "Data Center name is required");
                return;
            }
            if (serverHall == null || serverHall.trim().isEmpty()) {
                response.put("fail", true);
                response.put("message", "Server Hall is required");
                return;
            }
            if (row == null || row.trim().isEmpty()) {
                response.put("fail", true);
                response.put("message", "Row is required");
                return;
            }
            if (rackNo == null || rackNo.trim().isEmpty()) {
                response.put("fail", true);
                response.put("message", "Rack number is required");
                return;
            }
            if (applicationName == null || applicationName.trim().isEmpty()) {
                response.put("fail", true);
                response.put("message", "Application Name is required");
                return;
            }
            if (aoName == null || aoName.trim().isEmpty()) {
                response.put("fail", true);
                response.put("message", "AO Name is required");
                return;
            }
            if (ratedPower == null || ratedPower.trim().isEmpty()) {
                response.put("fail", true);
                response.put("message", "Rated Power is required");
                return;
            }

            // Validate numeric fields
            try {
                Double.parseDouble(ratedPower.trim());
            } catch (NumberFormatException e) {
                response.put("fail", true);
                response.put("message", "Rated Power must be a valid number");
                return;
            }

            if (rackService == null) {
                rackService = new PDURackService();
            }

            String[] rackData = new String[7];
            rackData[0] = dcName.trim();
            rackData[1] = serverHall.trim();
            rackData[2] = row.trim();
            rackData[3] = rackNo.trim();
            rackData[4] = applicationName.trim();
            rackData[5] = aoName.trim();
            rackData[6] = ratedPower.trim();

            String currentUser = user.getUsername();

            JSONObject addResult = rackService.addRackManually(rackData, currentUser, "Manual addition via web UI");

            for (String key : addResult.keySet()) {
                response.put(key, addResult.get(key));
            }

            LOGGER.info("Manual rack addition completed");

        } catch (Exception e) {
            LOGGER.severe("Error in manual rack addition: " + e.getMessage());
            e.printStackTrace();
            response.put("fail", true);
            response.put("message", "Addition failed: " + e.getMessage());
        }
    }
}