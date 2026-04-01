define([
    'jquery',
    'module'
], function($, module) {
    'use strict';

    console.log('=== PDU Form Module Loading ===');
    console.log('jQuery version:', $.fn.jquery);

    var refreshInterval = null;
    var REFRESH_INTERVAL_MS = 30000; // 30 seconds refresh interval
    var lastServerHall = null;
    var lastRow = null;
    var currentMode = 'csv'; // Track current mode

    // Function to refresh all dropdown data based on current selections
    function refreshAllData() {
        if (isRefreshing) {
            console.log('Refresh already in progress, skipping...');
            return;
        }

        isRefreshing = true;
        console.log('🔄 Auto-refreshing data at:', new Date().toLocaleTimeString());

        // Refresh server halls
        loadServerHalls();

        // If we have a selected server hall, refresh rows
        var currentServerHall = $('#server-hall-input').val();
        if (currentServerHall && currentServerHall.trim() !== '') {
            setTimeout(function() {
                loadRows(currentServerHall);

                // If we have a selected row, refresh racks
                var currentRow = $('#row-input').val();
                if (currentRow && currentRow.trim() !== '') {
                    setTimeout(function() {
                        loadRacks(currentServerHall, currentRow);

                        // If we have a selected rack, refresh rack data
                        var currentRack = $('#rack-input').val();
                        if (currentRack && currentRack.trim() !== '') {
                            setTimeout(function() {
                                loadRackData(currentRack);
                            }, 300);
                        }
                    }, 200);
                }
            }, 100);
        }

        setTimeout(function() {
            isRefreshing = false;
        }, 2000);
    }

    // Function to start auto-refresh interval
    function startAutoRefresh() {
        if (refreshInterval) {
            clearInterval(refreshInterval);
        }

        refreshInterval = setInterval(function() {
            console.log('Auto-refresh triggered');
            refreshAllData();
        }, REFRESH_INTERVAL_MS);

        console.log('Auto-refresh started - refreshing every', REFRESH_INTERVAL_MS / 1000, 'seconds');
    }

    // Function to stop auto-refresh interval
    function stopAutoRefresh() {
        if (refreshInterval) {
            clearInterval(refreshInterval);
            refreshInterval = null;
            console.log('Auto-refresh stopped');
        }
    }

    // Function to set custom refresh interval (in seconds)
    function setRefreshInterval(seconds) {
        if (seconds && seconds > 0) {
            REFRESH_INTERVAL_MS = seconds * 1000;
            if (refreshInterval) {
                startAutoRefresh(); // Restart with new interval
            }
            console.log('Refresh interval updated to', seconds, 'seconds');
        }
    }

    // Add a flag to prevent recursive event triggers
    var isUpdating = false;
    var eventSuppressionCount = 0;

    // Helper function to safely trigger events without recursion
    function safeTrigger(element, eventType) {
        if (isUpdating) {
            console.log('Skipping event trigger to prevent recursion:', eventType);
            return;
        }

        try {
            isUpdating = true;
            eventSuppressionCount++;
            element.trigger(eventType);
        } finally {
            eventSuppressionCount--;
            if (eventSuppressionCount === 0) {
                isUpdating = false;
            }
        }
    }

    // Helper function to safely set value without triggering events
    function safeSetValue(element, value) {
        if (isUpdating) return;

        try {
            isUpdating = true;
            element.val(value);
        } finally {
            isUpdating = false;
        }
    }

    // ============ FUNCTION TO LOAD SERVER HALLS ============
    function loadServerHalls() {
        console.log('Loading server halls...');

        var xhr = new XMLHttpRequest();
        xhr.open('GET', '/sbicsvimport/csv/upload/getServerHalls', true);
        xhr.setRequestHeader('Cache-Control', 'no-cache');

        xhr.onload = function() {
            if (xhr.status === 200) {
                try {
                    var response = JSON.parse(xhr.responseText);
                    console.log('Server halls response:', response);

                    var datalist = $('#server-hall-list');
                    datalist.empty();

                    if (response && response.success === true && Array.isArray(response.halls)) {
                        if (response.halls.length > 0) {
                            response.halls.forEach(function(hall) {
                                var hallName = typeof hall === 'object' ? hall.name : hall;
                                datalist.append('<option value="' + hallName + '">' + hallName + '</option>');
                            });
                            console.log('Added ' + response.halls.length + ' server halls to datalist');
                        } else {
                            console.log('No server halls found in response');
                        }
                    } else {
                        console.warn('Invalid response format:', response);
                    }
                } catch (e) {
                    console.error('Error parsing server halls:', e);
                }
            } else {
                console.error('Failed to load server halls. Status:', xhr.status);
            }
        };

        xhr.onerror = function() {
            console.error('Network error loading server halls');
        };

        xhr.send();
    }

    // ============ FUNCTION TO LOAD ROWS ============
    function loadRows(serverHall) {
        if (!serverHall || serverHall.trim() === '') {
            console.log('No server hall selected, skipping row load');
            return;
        }

        console.log('Loading rows for server hall:', serverHall);

        // Clear existing rows and racks
        $('#row-list').empty();
        $('#rack-list').empty();
        $('#row-input').val('');
        $('#rack-input').val('');

        var url = '/sbicsvimport/csv/upload/getRows?dcName=SBI%20DC&serverHall=' + encodeURIComponent(serverHall.trim());
        console.log('Request URL:', url);

        var xhr = new XMLHttpRequest();
        xhr.open('GET', url, true);
        xhr.setRequestHeader('Cache-Control', 'no-cache');

        xhr.onload = function() {
            console.log('Rows response status:', xhr.status);
            if (xhr.status === 200) {
                try {
                    var response = JSON.parse(xhr.responseText);
                    console.log('Rows response data:', response);

                    var datalist = $('#row-list');
                    datalist.empty();

                    if (response && response.success === true && Array.isArray(response.rows)) {
                        if (response.rows.length > 0) {
                            response.rows.forEach(function(row) {
                                // IMPORTANT FIX: Check if row is object or string
                                var rowValue;
                                if (typeof row === 'object') {
                                    // Extract from object - use 'name' or 'value' field
                                    rowValue = row.name || row.value || JSON.stringify(row);
                                } else {
                                    rowValue = row;
                                }
                                console.log('Adding row option:', rowValue);
                                datalist.append('<option value="' + rowValue + '">' + rowValue + '</option>');
                            });
                            console.log('Added ' + response.rows.length + ' rows to datalist');
                        } else {
                            console.log('No rows found for server hall:', serverHall);
                            datalist.append('<option value="" disabled>No rows available</option>');
                        }
                    } else {
                        console.warn('Invalid rows response format:', response);
                        // Fallback: try to extract rows from different structure
                        if (response && response.rows) {
                            var rowsArray = response.rows;
                            if (Array.isArray(rowsArray)) {
                                rowsArray.forEach(function(row) {
                                    var rowValue = typeof row === 'object' ? (row.name || row.value) : row;
                                    if (rowValue) {
                                        datalist.append('<option value="' + rowValue + '">' + rowValue + '</option>');
                                    }
                                });
                            }
                        }
                    }
                } catch (e) {
                    console.error('Error parsing rows:', e);
                    showErrorPopup('Error', 'Failed to load rows data');
                }
            } else {
                console.error('Failed to load rows. Status:', xhr.status);
                showErrorPopup('Error', 'Failed to load rows. Please try again.');
            }
        };

        xhr.onerror = function() {
            console.error('Network error loading rows');
            showErrorPopup('Network Error', 'Unable to connect to server');
        };

        xhr.send();
    }

    // ============ FUNCTION TO LOAD RACKS ============
    function loadRacks(serverHall, row) {
        if (!serverHall || serverHall.trim() === '' || !row || row.trim() === '') {
            console.log('Missing server hall or row, skipping rack load');
            return;
        }

        console.log('Loading racks for server hall:', serverHall, 'row:', row);

        // Clear existing racks
        $('#rack-list').empty();
        $('#rack-input').val('');

        var url = '/sbicsvimport/csv/upload/getRacks?dcName=SBI%20DC&serverHall=' +
            encodeURIComponent(serverHall.trim()) + '&row=' + encodeURIComponent(row.trim());
        console.log('Request URL:', url);

        var xhr = new XMLHttpRequest();
        xhr.open('GET', url, true);
        xhr.setRequestHeader('Cache-Control', 'no-cache');

        xhr.onload = function() {
            console.log('Racks response status:', xhr.status);
            if (xhr.status === 200) {
                try {
                    var response = JSON.parse(xhr.responseText);
                    console.log('Racks response data:', response);

                    var datalist = $('#rack-list');
                    datalist.empty();

                    if (response && response.success === true && Array.isArray(response.racks)) {
                        if (response.racks.length > 0) {
                            response.racks.forEach(function(rack) {
                                // IMPORTANT FIX: Check if rack is object or string
                                var rackValue;
                                if (typeof rack === 'object') {
                                    // Extract from object - use 'name' or 'value' field
                                    rackValue = rack.name || rack.value || rack.rackNo || JSON.stringify(rack);
                                } else {
                                    rackValue = rack;
                                }
                                console.log('Adding rack option:', rackValue);
                                datalist.append('<option value="' + rackValue + '">' + rackValue + '</option>');
                            });
                            console.log('Added ' + response.racks.length + ' racks to datalist');
                        } else {
                            console.log('No racks found for server hall:', serverHall, 'row:', row);
                            datalist.append('<option value="" disabled>No racks available</option>');
                        }
                    } else {
                        console.warn('Invalid racks response format:', response);
                        // Fallback: try to extract racks from different structure
                        if (response && response.racks) {
                            var racksArray = response.racks;
                            if (Array.isArray(racksArray)) {
                                racksArray.forEach(function(rack) {
                                    var rackValue = typeof rack === 'object' ? (rack.name || rack.value || rack.rackNo) : rack;
                                    if (rackValue) {
                                        datalist.append('<option value="' + rackValue + '">' + rackValue + '</option>');
                                    }
                                });
                            }
                        }
                    }
                } catch (e) {
                    console.error('Error parsing racks:', e);
                    showErrorPopup('Error', 'Failed to load racks data');
                }
            } else {
                console.error('Failed to load racks. Status:', xhr.status);
                showErrorPopup('Error', 'Failed to load racks. Please try again.');
            }
        };

        xhr.onerror = function() {
            console.error('Network error loading racks');
            showErrorPopup('Network Error', 'Unable to connect to server');
        };

        xhr.send();
    }

    // ============ FUNCTION TO LOAD EXISTING RACK DATA ============
    function loadRackData(rackNo) {
        if (!rackNo) return;

        console.log('Loading rack data for:', rackNo);

        var xhr = new XMLHttpRequest();
        xhr.open('GET', '/sbicsvimport/csv/upload/getPDURack?rackNo=' + encodeURIComponent(rackNo), true);

        xhr.onload = function() {
            if (xhr.status === 200) {
                try {
                    var response = JSON.parse(xhr.responseText);
                    console.log('Rack data response:', response);

                    if (response.success) {
                        try {
                            isUpdating = true;
                            $('#app-name').val(response.applicationName || '');
                            $('#ao-name').val(response.aoName || '');
                            $('#rated-power').val(response.ratedPower || '');

                            if (!$('#server-hall-input').val() && response.serverHall) {
                                $('#server-hall-input').val(response.serverHall);
                            }
                            if (!$('#row-input').val() && response.row) {
                                $('#row-input').val(response.row);
                            }
                        } finally {
                            isUpdating = false;
                        }
                    }
                } catch (e) {
                    console.log('Error parsing response:', e);
                }
            }
        };

        xhr.onerror = function() {
            console.error('Network error loading rack data');
        };

        xhr.send();
    }

    // ============ FUNCTION TO SUBMIT MANUAL RACK DATA ============
    function submitRackData() {
        if (isUpdating) {
            console.log('Skipping submit - update in progress');
            return;
        }

        var dcName = $('#dc-name').val() || 'SBI DC';
        var serverHall = $('#server-hall-input').val().trim();
        var row = $('#row-input').val().trim();
        var rackNo = $('#rack-input').val().trim();
        var appName = $('#app-name').val().trim();
        var aoName = $('#ao-name').val().trim();
        var ratedPower = $('#rated-power').val().trim();

        if (!serverHall) {
            showErrorPopup('Missing Field', 'Please enter or select Server Hall');
            return;
        }
        if (!row) {
            showErrorPopup('Missing Field', 'Please enter or select Row');
            return;
        }
        if (!rackNo) {
            showErrorPopup('Missing Field', 'Please enter or select Rack Number');
            return;
        }
        if (!appName) {
            showErrorPopup('Missing Field', 'Please enter Application Name');
            return;
        }
        if (!aoName) {
            showErrorPopup('Missing Field', 'Please enter AO Name');
            return;
        }
        if (!ratedPower) {
            showErrorPopup('Missing Field', 'Please enter Rated Power');
            return;
        }

        if (isNaN(parseFloat(ratedPower)) || parseFloat(ratedPower) < 0) {
            showErrorPopup('Invalid Input', 'Rated Power must be a valid positive number');
            return;
        }

        console.log('Submitting manual rack data:', {
            dcName: dcName,
            serverHall: serverHall,
            row: row,
            rackNo: rackNo,
            appName: appName,
            aoName: aoName,
            ratedPower: ratedPower
        });

        var submitBtn = $('#submit');
        var originalText = submitBtn.text();
        submitBtn.prop('disabled', true).text('Submitting...');

        var params = new URLSearchParams();
        params.append('action', 'addRackManually');
        params.append('dcName', dcName);
        params.append('serverHall', serverHall);
        params.append('row', row);
        params.append('rackNo', rackNo);
        params.append('applicationName', appName);
        params.append('aoName', aoName);
        params.append('ratedPower', ratedPower);

        var xhr = new XMLHttpRequest();
        xhr.open('POST', '/sbicsvimport/csv/upload', true);
        xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');
        xhr.timeout = 30000;

        xhr.onload = function() {
            submitBtn.prop('disabled', false).text(originalText);

            if (xhr.status === 200) {
                try {
                    var response = JSON.parse(xhr.responseText);
                    console.log('Manual submission response:', response);

                    if (response.success) {
                        var message = response.isNew ?
                            'New rack has been added successfully!' :
                            'Rack has been updated successfully!';

                        if (response.folder) {
                            message += '\n\nStored in folder: ' + response.folder;
                        }

                        showSuccessPopup('Success', message);

                        var currentServerHall = $('#server-hall-input').val();
                        var currentRow = $('#row-input').val();
                        if (currentServerHall && currentRow) {
                            loadRacks(currentServerHall, currentRow);
                        }

                        setTimeout(function() {
                            resetForm();
                        }, 500);
                    } else {
                        showErrorPopup('Submission Failed', response.message || 'Failed to save rack data.');
                    }
                } catch (e) {
                    console.error('Error parsing response:', e);
                    showErrorPopup('Server Error', 'Error processing server response. Please try again.');
                }
            } else {
                showErrorPopup('Submission Failed', 'HTTP Error ' + xhr.status + '. Please try again.');
            }
        };

        xhr.onerror = function() {
            submitBtn.prop('disabled', false).text(originalText);
            showErrorPopup('Network Error', 'Unable to connect to the server. Please check your internet connection.');
        };

        xhr.ontimeout = function() {
            submitBtn.prop('disabled', false).text(originalText);
            showErrorPopup('Timeout Error', 'The request timed out. Please try again.');
        };

        xhr.send(params.toString());
    }

    // ============ FUNCTION FOR CSV FILE UPLOAD ============
    function uploadCSVFile(file, isConfirmed, overrideExisting) {
        if (!file) {
            showErrorPopup('No File', 'Please select a CSV file to upload');
            return;
        }

        // Default overrideExisting to true if not specified
        if (overrideExisting === undefined) {
            overrideExisting = true;
        }

        var submitBtn = $('#submit');
        var originalText = submitBtn.text();
        submitBtn.prop('disabled', true).text('Processing...');

        var reader = new FileReader();

        reader.onload = function(e) {
            var csvContent = e.target.result;

            var xhr = new XMLHttpRequest();
            xhr.open('POST', '/sbicsvimport/csv/upload', true);
            xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');
            xhr.timeout = 60000;

            xhr.onload = function() {
                submitBtn.prop('disabled', false).text(originalText);

                if (xhr.status === 200) {
                    try {
                        var response = JSON.parse(xhr.responseText);
                        console.log("CSV upload response:", response);

                        if (response.templateError === true && response.errors > 10) {
                            showTemplateErrorPopup('⚠️ Template Format Error',
                                'You are not following the proper template.\n\n' +
                                'Errors found: ' + response.errors + ' rows with validation issues.\n\n' +
                                'Please contact OEM for assistance with the correct CSV format.');
                            $('#csvFile').val('');
                            return;
                        }

                        if (response.requiresConfirmation && overrideExisting) {
                            console.log('Confirmation required');
                            if (response.existingRacks && response.existingRacks.length > 0) {
                                showRackSelectionPopup(response.existingRacks, file);
                            } else if (response.existingRows && response.existingRows.length > 0) {
                                var basicRacks = [];
                                for (var i = 0; i < response.existingRows.length; i++) {
                                    basicRacks.push({
                                        rowNumber: response.existingRows[i],
                                        serverHall: 'Unknown',
                                        row: 'Unknown',
                                        rackNo: 'Unknown',
                                        displayName: 'Row ' + response.existingRows[i]
                                    });
                                }
                                showRackSelectionPopup(basicRacks, file);
                            } else {
                                var rowList = response.existingRows.join(', ');
                                var confirmMessage = 'The following rows contain racks that already exist:\n\n' +
                                    'CSV Row NO: ' + rowList + '\n\n' +
                                    'Do you want to override these racks?';

                                showConfirmPopup(
                                    '⚠️ Existing Racks Found',
                                    confirmMessage,
                                    function() {
                                        uploadCSVFile(file, true, true);
                                    },
                                    function() {
                                        showInfoPopup('Import Cancelled', 'CSV import was cancelled. No changes were made.');
                                        $('#csvFile').val('');
                                    }
                                );
                            }
                            return;
                        }

                        if (response.success && response.errors === 0) {
                            var message = response.message || 'CSV file imported successfully!\n\n';
                            if (response.created > 0) {
                                message += '✅ Created: ' + response.created + '\n';
                            }
                            if (response.updated > 0) {
                                message += '🔄 Updated: ' + response.updated + '\n';
                            }
                            if (response.skippedRows > 0) {
                                message += '⏭️ Skipped: ' + response.skippedRows + '\n';
                            }

                            showSuccessPopup('✅ Import Successful', message);
                            loadServerHalls();
                            setTimeout(function() { resetForm(); }, 500);

                        } else if (response.errors > 0 || response.fail === true) {
                            var errorTitle = '❌ Import Failed';
                            var errorMessage = 'CSV import was unsuccessful. No data has been added to the system.\n\n';
                            errorMessage += 'The following errors were found:\n\n';

                            if (response.errorDetails && response.errorDetails.length > 0) {
                                for (var i = 0; i < response.errorDetails.length; i++) {
                                    errorMessage += '• ' + response.errorDetails[i] + '\n';
                                }
                            } else {
                                errorMessage += '• ' + (response.message || 'Unknown error occurred');
                            }

                            showDetailedErrorPopup(errorTitle, errorMessage);
                            setTimeout(function() { $('#csvFile').val(''); }, 500);
                        }

                    } catch (e) {
                        console.error('Error parsing response:', e);
                        showErrorPopup('Error', 'Invalid server response');
                        setTimeout(function() { $('#csvFile').val(''); }, 500);
                    }
                } else {
                    showErrorPopup('Import Failed', 'Server returned error (HTTP ' + xhr.status + ')');
                    setTimeout(function() { $('#csvFile').val(''); }, 500);
                }
            };

            xhr.onerror = function() {
                submitBtn.prop('disabled', false).text(originalText);
                showErrorPopup('Network Error', 'Unable to connect to the server.');
            };

            xhr.ontimeout = function() {
                submitBtn.prop('disabled', false).text(originalText);
                showErrorPopup('Timeout Error', 'The request timed out. Please try again.');
            };

            var params = 'csvContent=' + encodeURIComponent(csvContent) +
                '&delimiter=,' +
                '&hasHeader=true' +
                '&updateMode=both' +
                '&action=importPDUCSV' +
                '&overrideExisting=' + overrideExisting;

            if (isConfirmed) {
                params += '&confirmed=true';
                console.log('Sending with confirmation flag = true');
            }

            xhr.send(params);
        };

        reader.onerror = function() {
            submitBtn.prop('disabled', false).text(originalText);
            showErrorPopup('File Error', 'Could not read the file.');
        };

        reader.readAsText(file);
    }

function uploadCSVWithSkipExisting(file) {
    if (!file) return;

    var submitBtn = $('#submit');
    var originalText = submitBtn.text();
    submitBtn.prop('disabled', true).text('Processing new data only...');

    var reader = new FileReader();

    reader.onload = function(e) {
        var csvContent = e.target.result;

        var xhr = new XMLHttpRequest();
        xhr.open('POST', '/sbicsvimport/csv/upload', true);
        xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');
        xhr.timeout = 60000;

        xhr.onload = function() {
            submitBtn.prop('disabled', false).text(originalText);

            if (xhr.status === 200) {
                try {
                    var response = JSON.parse(xhr.responseText);
                    console.log("CSV upload response (skip existing):", response);

                    if (response.success) {
                        var message = response.message || 'CSV file processed successfully!\n\n';
                        if (response.created > 0) {
                            message += '✅ New racks added: ' + response.created + '\n';
                        }
                        if (response.skippedRows > 0) {
                            message += '⏭️ Existing racks skipped: ' + response.skippedRows + '\n';
                        }
                        if (response.updated === 0 && response.created === 0) {
                            message += 'ℹ️ No new data found. All racks already exist.';
                        }

                        showSuccessPopup('✅ Import Complete', message);
                        loadServerHalls();
                        setTimeout(function() { resetForm(); }, 500);
                    } else {
                        showErrorPopup('Import Failed', response.message || 'Unknown error occurred');
                        $('#csvFile').val('');
                    }
                } catch (e) {
                    console.error('Error parsing response:', e);
                    showErrorPopup('Error', 'Invalid server response');
                    $('#csvFile').val('');
                }
            } else {
                showErrorPopup('Import Failed', 'Server returned error (HTTP ' + xhr.status + ')');
                $('#csvFile').val('');
            }
        };

        xhr.onerror = function() {
            submitBtn.prop('disabled', false).text(originalText);
            showErrorPopup('Network Error', 'Unable to connect to the server.');
        };

        xhr.ontimeout = function() {
            submitBtn.prop('disabled', false).text(originalText);
            showErrorPopup('Timeout Error', 'The request timed out. Please try again.');
        };

        // Send with overrideExisting=false to only add new racks
        var params = 'csvContent=' + encodeURIComponent(csvContent) +
            '&delimiter=,' +
            '&hasHeader=true' +
            '&updateMode=both' +
            '&action=importPDUCSV' +
            '&confirmed=true' +
            '&overrideExisting=false';  // This tells server to only add new racks, don't update existing

        xhr.send(params);
    };

    reader.onerror = function() {
        submitBtn.prop('disabled', false).text(originalText);
        showErrorPopup('File Error', 'Could not read the file.');
    };

    reader.readAsText(file);
}
    // ============ POPUP FUNCTIONS ============

    function showTemplateErrorPopup(title, message) {
        var popupHtml = `
            <div id="template-error-popup" class="popup" style="display:none; background:#fff; border-left:5px solid #ff6b6b; position:fixed; top:50%; left:50%; transform:translate(-50%,-50%); z-index:10000; max-width:500px; width:90%; padding:25px; text-align:center; border-radius:8px; box-shadow:0 5px 30px rgba(0,0,0,0.3);">
                <div class="close-btn" style="position:absolute; top:10px; right:15px; font-size:24px; cursor:pointer; color:#999;" onclick="$('#template-error-popup').fadeOut(300);">&times;</div>
                <div style="font-size:48px; margin-bottom:15px;">⚠️</div>
                <h2 style="color:#ff6b6b; font-size:24px; font-weight:600;">${title}</h2>
                <p style="margin:20px 0; line-height:1.6; white-space:pre-wrap;">${message}</p>
                <button id="template-error-ok" style="width:100%; margin-top:15px; padding:12px 0; background:#ff6b6b; color:#fff; border:0; border-radius:4px; font-size:16px; font-weight:bold; cursor:pointer;">Contact Support</button>
            </div>
        `;

        $('body').append(popupHtml);
        $('#template-error-popup').fadeIn(300);

        $('#template-error-ok').on('click', function() {
            $('#template-error-popup').fadeOut(300);
            window.location.href = "mailto:techsupport@ked-technology.com?subject=CSV%20Upload%20Template%20Help%20For%20SBI%20HYD%20DC";
        });
    }

    function showDetailedErrorPopup(title, detailedMessage) {
        $('#success-popup, #error-popup, #info-popup, #confirm-popup').fadeOut(100);

        if ($('#detailed-error-popup').length === 0) {
            $('body').append(`
                <div id="detailed-error-popup" class="popup" style="display:none; background:#fff; border-left:5px solid #dc3545; position:fixed; top:50%; left:50%; transform:translate(-50%,-50%); z-index:10000; max-width:500px; width:95%; padding:25px; text-align:center; border-radius:8px; box-shadow:0 5px 30px rgba(0,0,0,0.3);">
                    <div style="position:absolute; top:10px; right:15px; font-size:24px; cursor:pointer; color:#999;" onclick="$('#detailed-error-popup').fadeOut(300);">&times;</div>
                    <img src="Public/img/404-tick.png" style="width:70px; margin-top:-15%; border-radius:50%; box-shadow:0 2px 5px rgba(0,0,0,0.2);">
                    <h2 style="color:#dc3545; font-size:28px; font-weight:600; margin:20px 0 10px;">${title}</h2>
                    <div id="detailed-error-message" style="margin:15px 0; max-height:300px; overflow-y:auto; text-align:left; background:#f8f8f8; padding:15px; border-radius:6px; font-family:monospace; font-size:13px; line-height:1.6; white-space:pre-wrap; border:1px solid #ddd;"></div>
                    <button id="detailed-error-ok" style="width:100%; margin-top:15px; padding:12px 0; background:#dc3545; color:#fff; border:0; border-radius:4px; font-size:16px; font-weight:bold; cursor:pointer;">OK</button>
                </div>
            `);
        }

        $('#detailed-error-popup h2').text(title);
        $('#detailed-error-message').text(detailedMessage);
        $('#detailed-error-popup').fadeIn(300);

        $('#detailed-error-ok').off('click').on('click', function() {
            $('#detailed-error-popup').fadeOut(300);
        });
    }

    function showErrorPopup(title, message) {
        $('#confirm-popup').fadeOut(100);

        if ($('#error-popup').length === 0) {
            $('body').append(`
                <div id="error-popup" class="popup" style="display:none; background:#fff; border-left:5px solid #dc3545; position:fixed; top:50%; left:50%; transform:translate(-50%,-50%); z-index:10000; max-width:400px; width:90%; padding:20px; text-align:center; border-radius:4px; box-shadow:0 5px 30px rgba(0,0,0,0.3);">
                    <div style="position:absolute; top:10px; right:15px; font-size:24px; cursor:pointer; color:#999;" onclick="$('#error-popup').fadeOut(300);">&times;</div>
                    <img src="Public/img/404-tick.png" style="width:80px; margin-top:-15%; border-radius:50%; box-shadow:0 2px 5px rgba(0,0,0,0.2);">
                    <h2 style="color:#dc3545; font-size:38px; font-weight:500; margin:30px 0 10px;">${title}</h2>
                    <p id="error-message" style="margin:20px 0; line-height:1.5; max-height:200px; overflow-y:auto; text-align:left; background:#f8f8f8; padding:10px; border-radius:4px; font-family:monospace; white-space:pre-wrap;">${message}</p>
                    <button id="error-popup-ok" style="width:100%; margin-top:20px; padding:10px 0; background:#dc3545; color:#fff; border:0; border-radius:4px; font-size:18px; cursor:pointer;">OK</button>
                </div>
            `);
        }

        $('#error-popup h2').text(title || 'Error!');
        $('#error-message').text(message || 'An error occurred.');
        $('#error-popup').fadeIn(300);

        $('#error-popup-ok').off('click').on('click', function() {
            $('#error-popup').fadeOut(300);
        });
    }

    function showSuccessPopup(title, message) {
        $('#success-popup').remove();

        var popupHtml = `
            <div id="success-popup" class="popup" style="display:none; background:#fff; border-left:5px solid #28a745; position:fixed; top:50%; left:50%; transform:translate(-50%,-50%); z-index:10000; max-width:400px; width:90%; padding:20px; text-align:center; border-radius:4px; box-shadow:0 5px 30px rgba(0,0,0,0.3);">
                <div class="close-btn" style="position:absolute; top:10px; right:15px; font-size:24px; cursor:pointer; color:#999;" onclick="$('#success-popup').fadeOut(300);">&times;</div>
                <img src="Public/img/404-tick.png" style="width:80px; margin-top:-15%; border-radius:50%; box-shadow:0 2px 5px rgba(0,0,0,0.2);">
                <h2 style="color:#28a745; font-size:38px; font-weight:500; margin:30px 0 10px;">${title}</h2>
                <p id="success-message" style="margin:20px 0; line-height:1.5; white-space:pre-wrap;">${message}</p>
                <button id="success-popup-ok" style="width:100%; margin-top:20px; padding:10px 0; background:#28a745; color:#fff; border:0; border-radius:4px; font-size:18px; cursor:pointer;">OK</button>
            </div>
        `;

        $('body').append(popupHtml);
        $('#success-popup').fadeIn(300);

        $('#success-popup-ok').off('click').on('click', function() {
            $('#success-popup').fadeOut(300);
        });
    }

    function showInfoPopup(title, message) {
        $('#info-popup').remove();

        var popupHtml = `
            <div id="info-popup" class="popup" style="display:none; background:#fff; border-left:5px solid #17a2b8; position:fixed; top:50%; left:50%; transform:translate(-50%,-50%); z-index:10000; max-width:400px; width:90%; padding:20px; text-align:center; border-radius:4px; box-shadow:0 5px 30px rgba(0,0,0,0.3);">
                <div class="close-btn" style="position:absolute; top:10px; right:15px; font-size:24px; cursor:pointer; color:#999;" onclick="$('#info-popup').fadeOut(300);">&times;</div>
                <img src="Public/img/404-tick.png" style="width:80px; margin-top:-15%; border-radius:50%; box-shadow:0 2px 5px rgba(0,0,0,0.2);">
                <h2 style="color:#17a2b8; font-size:38px; font-weight:500; margin:30px 0 10px;">${title}</h2>
                <p id="info-message" style="margin:20px 0; line-height:1.5;">${message}</p>
                <button id="info-popup-ok" style="width:100%; margin-top:20px; padding:10px 0; background:#17a2b8; color:#fff; border:0; border-radius:4px; font-size:18px; cursor:pointer;">OK</button>
            </div>
        `;

        $('body').append(popupHtml);
        $('#info-popup').fadeIn(300);

        $('#info-popup-ok').off('click').on('click', function() {
            $('#info-popup').fadeOut(300);
        });

        setTimeout(function() {
            $('#info-popup').fadeOut(300);
        }, 3000);
    }

    function showConfirmPopup(title, message, onConfirm, onCancel) {
        console.log('Showing confirm popup:', title, message);

        $('#confirm-popup').remove();

        var popupHtml = `
            <div id="confirm-popup" class="popup" style="display:none; background:#fff; border-left:5px solid #ffc107; position:fixed; top:50%; left:50%; transform:translate(-50%,-50%); z-index:10000; max-width:500px; width:90%; padding:20px; text-align:center; border-radius:4px; box-shadow:0 5px 30px rgba(0,0,0,0.3);">
                <div class="close-btn" style="position:absolute; top:10px; right:15px; font-size:24px; cursor:pointer; color:#999;" onclick="$('#confirm-popup').fadeOut(300);">&times;</div>
                <img src="Public/img/404-tick.png" style="width:80px; margin-top:-15%; border-radius:50%; box-shadow:0 2px 5px rgba(0,0,0,0.2);">
                <h2 style="color:#ffc107; font-size:38px; font-weight:500; margin:30px 0 10px;">${title}</h2>
                <p id="confirm-message" style="margin:20px 0; line-height:1.6; font-size:16px; white-space:pre-wrap; max-height:200px; overflow-y:auto;">${message}</p>
                <div style="display:flex; justify-content:center; gap:15px; margin-top:25px;">
                    <button id="confirm-yes" style="flex:1; padding:12px 0; background:#28a745; color:#fff; border:0; border-radius:4px; font-size:16px; font-weight:bold; cursor:pointer;">YES, OVERRIDE</button>
                    <button id="confirm-no" style="flex:1; padding:12px 0; background:#dc3545; color:#fff; border:0; border-radius:4px; font-size:16px; font-weight:bold; cursor:pointer;">NO, CANCEL</button>
                </div>
            </div>
        `;

        $('body').append(popupHtml);
        $('#confirm-popup').fadeIn(300);

        $('#confirm-yes').off('click').on('click', function() {
            $('#confirm-popup').fadeOut(300);
            if (onConfirm && typeof onConfirm === 'function') {
                onConfirm();
            }
        });

        $('#confirm-no').off('click').on('click', function() {
            $('#confirm-popup').fadeOut(300);
            if (onCancel && typeof onCancel === 'function') {
                onCancel();
            }
        });
    }

    function showRackSelectionPopup(existingRacks, file) {
        $('#rack-selection-popup').remove();

        var racksHtml = '';
        for (var i = 0; i < existingRacks.length; i++) {
            var rack = existingRacks[i];
            racksHtml += `
                <div style="margin: 8px 0; padding: 8px 12px; background: #f8f9fa; border-radius: 6px; border-left: 3px solid #ffc107;">
                    <label style="display: flex; align-items: center; cursor: pointer;">
                        <input type="checkbox" class="rack-checkbox" data-row-number="${rack.rowNumber}" data-display-name="${rack.displayName}" style="margin-right: 12px; width: 16px; height: 16px;">
                        <div>
                            <div style="font-weight: 600; font-size: 13px;">${rack.displayName}</div>
                            <div style="font-size: 11px; color: #666;">Server Hall: ${rack.serverHall} | Row: ${rack.row} | Rack: ${rack.rackNo}</div>
                        </div>
                    </label>
                </div>
            `;
        }

        var popupHtml = `
            <div id="rack-selection-popup" style="display:none; position:fixed; top:50%; left:50%; transform:translate(-50%,-50%); z-index:10000; background:#fff; border-radius:12px; box-shadow:0 5px 30px rgba(0,0,0,0.3); width:600px; max-width:90%; max-height:80vh; overflow:hidden;">
                <div style="background:#ffc107; padding:5px;">
                    <div style="position:absolute; top:12px; right:20px; font-size:24px; cursor:pointer; color:#333; font-weight:bold;" onclick="$('#rack-selection-popup').fadeOut(300);">&times;</div>
                    <h2 style="margin:0; color:#333; font-size:16px;">⚠️ Existing Racks Found</h2>
                    <p style="margin:5px 0 0; color:#555; font-size:10px;">Select which racks you want to override:</p>
//                    <p style="margin:3px 0 0; color:#666; font-size:9px;">Found ${existingRacks.length} existing rack(s) in the CSV file</p>
                </div>

                <div style="padding:5px; max-height:calc(80vh - 160px); overflow-y:auto; margin:0;">
                    <div style="margin-bottom:12px; padding-bottom:8px; border-bottom:1px solid #eee;">
                        <label style="cursor: pointer; font-size:13px;">
                            <input type="checkbox" id="select-all-racks" style="margin-right: 8px;"> Select All Racks
                        </label>
                    </div>
                    ${racksHtml}
                </div>

                <div style="padding:10px; border-top:1px solid #eee; background:#fafafa;">
                    <div style="display:flex; gap:5px; flex-wrap:wrap;">
//                        <button id="upload-new-only-btn" style="flex:1; padding: 0; background:#17a2b8; color:#fff; border:none; border-radius:5px; font-size:13px; font-weight:bold; cursor:pointer; transition:all 0.2s;">
//                            📤 Upload New Data Only
//                        </button>
                        <button id="override-selected-btn" style="flex:1; padding: 0; background:#28a745; color:#fff; border:none; border-radius:5px; font-size:13px; font-weight:bold; cursor:pointer; transition:all 0.2s;">
                            ⚡ Override Selected
                        </button>
                        <button id="override-all-btn" style="flex:1; padding: 0; background:#007bff; color:#fff; border:none; border-radius:5px; font-size:13px; font-weight:bold; cursor:pointer; transition:all 0.2s;">
                            🔄 Override All
                        </button>
                        <button id="cancel-import-btn" style="flex:1; padding: 0; background:#dc3545; color:#fff; border:none; border-radius:5px; font-size:13px; font-weight:bold; cursor:pointer; transition:all 0.2s;">
                            ❌ Cancel
                        </button>
                    </div>
                    <div style="margin-top:10px; padding:8px; background:#e9ecef; border-radius:5px; font-size:11px; color:#495057; text-align:center;">
                        <strong>💡 Tip:</strong> "Upload New Data Only" will skip all existing racks and only add new ones.
                    </div>
                </div>
            </div>
        `;

        $('body').append(popupHtml);
        $('#rack-selection-popup').fadeIn(300);

        // Select All functionality
        $('#select-all-racks').off('click').on('click', function() {
            var isChecked = $(this).prop('checked');
            $('.rack-checkbox').prop('checked', isChecked);
        });

        // Also update the "Select All" checkbox when individual checkboxes change
        $(document).on('change', '.rack-checkbox', function() {
            var totalCheckboxes = $('.rack-checkbox').length;
            var checkedCheckboxes = $('.rack-checkbox:checked').length;
            $('#select-all-racks').prop('checked', totalCheckboxes === checkedCheckboxes);
        });

        // Upload New Data Only button - skip all existing racks, only add new ones
//        $('#upload-new-only-btn').off('click').on('click', function() {
//            $('#rack-selection-popup').fadeOut(300);
//            uploadCSVWithSkipExisting(file);
//        });

        // Override Selected button
        $('#override-selected-btn').off('click').on('click', function() {
            var selectedRacks = [];
            $('.rack-checkbox:checked').each(function() {
                var rowNumber = $(this).data('row-number');
                selectedRacks.push(rowNumber);
            });

            if (selectedRacks.length === 0) {
                showErrorPopup('No Selection', 'Please select at least one rack to override, or choose "Upload New Data Only".');
                return;
            }

            $('#rack-selection-popup').fadeOut(300);
            uploadCSVWithSelectedRacks(file, selectedRacks);
        });

        // Override All button
        $('#override-all-btn').off('click').on('click', function() {
            $('#rack-selection-popup').fadeOut(300);
            uploadCSVFile(file, true);
        });

        // Cancel button
        $('#cancel-import-btn').off('click').on('click', function() {
            $('#rack-selection-popup').fadeOut(300);
            showInfoPopup('Import Cancelled', 'CSV import was cancelled. No changes were made.');
            $('#csvFile').val('');
        });
    }

    function uploadCSVWithSelectedRacks(file, selectedRows) {
        if (!file) return;

        var submitBtn = $('#submit');
        var originalText = submitBtn.text();
        submitBtn.prop('disabled', true).text('Processing...');

        var reader = new FileReader();

        reader.onload = function(e) {
            var csvContent = e.target.result;

            var xhr = new XMLHttpRequest();
            xhr.open('POST', '/sbicsvimport/csv/upload', true);
            xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');
            xhr.timeout = 60000;

            xhr.onload = function() {
                submitBtn.prop('disabled', false).text(originalText);

                if (xhr.status === 200) {
                    try {
                        var response = JSON.parse(xhr.responseText);
                        console.log("CSV upload response:", response);

                        if (response.success) {
                            showSuccessPopup('✅ Import Successful', response.message);
                            loadServerHalls();
                            setTimeout(function() { resetForm(); }, 500);
                        } else {
                            showErrorPopup('Import Failed', response.message || 'Unknown error occurred');
                            $('#csvFile').val('');
                        }
                    } catch (e) {
                        console.error('Error parsing response:', e);
                        showErrorPopup('Error', 'Invalid server response');
                        $('#csvFile').val('');
                    }
                } else {
                    showErrorPopup('Import Failed', 'Server returned error (HTTP ' + xhr.status + ')');
                    $('#csvFile').val('');
                }
            };

            xhr.onerror = function() {
                submitBtn.prop('disabled', false).text(originalText);
                showErrorPopup('Network Error', 'Unable to connect to the server.');
            };

            xhr.ontimeout = function() {
                submitBtn.prop('disabled', false).text(originalText);
                showErrorPopup('Timeout Error', 'The request timed out. Please try again.');
            };

            var params = 'csvContent=' + encodeURIComponent(csvContent) +
                '&delimiter=,' +
                '&hasHeader=true' +
                '&updateMode=both' +
                '&action=importPDUCSV' +
                '&confirmed=true' +
                '&selectedRows=' + encodeURIComponent(JSON.stringify(selectedRows));

            xhr.send(params);
        };

        reader.onerror = function() {
            submitBtn.prop('disabled', false).text(originalText);
            showErrorPopup('File Error', 'Could not read the file.');
        };

        reader.readAsText(file);
    }

    // ============ EVENT HANDLERS WITH RECURSION PROTECTION ============

    function onServerHallChange() {
        if (isUpdating) {
            console.log('Skipping server hall change handler - update in progress');
            return;
        }

        var serverHall = $('#server-hall-input').val();
        console.log('Server hall changed to:', serverHall);

        if (serverHall && serverHall.trim() !== '') {
            loadRows(serverHall);
        } else {
            try {
                isUpdating = true;
                $('#row-list').empty();
                $('#rack-list').empty();
                $('#row-input').val('');
                $('#rack-input').val('');
            } finally {
                isUpdating = false;
            }
        }
    }

    function onRowChange() {
        if (isUpdating) {
            console.log('Skipping row change handler - update in progress');
            return;
        }

        var serverHall = $('#server-hall-input').val();
        var row = $('#row-input').val();
        console.log('Row changed to:', row, 'Server hall:', serverHall);

        if (serverHall && row && row.trim() !== '') {
            loadRacks(serverHall, row);
        } else {
            try {
                isUpdating = true;
                $('#rack-list').empty();
                $('#rack-input').val('');
            } finally {
                isUpdating = false;
            }
        }
    }

    function onRackChange() {
        if (isUpdating) {
            console.log('Skipping rack change handler - update in progress');
            return;
        }

        var rackNo = $('#rack-input').val();
        console.log('Rack changed to:', rackNo);

        if (rackNo && rackNo.trim() !== '') {
            loadRackData(rackNo);
        }
    }

    // ============ HELPER FUNCTIONS ============

    function clearFormFields() {
        $('#app-name').val('');
        $('#ao-name').val('');
        $('#rated-power').val('');
    }

    function resetForm() {
        try {
            isUpdating = true;
            $('#contact-form')[0].reset();
            loadServerHalls();

            $('#server-hall-input').val('');
            $('#row-input').val('');
            $('#rack-input').val('');
            $('#app-name').val('');
            $('#ao-name').val('');
            $('#rated-power').val('');

            $('#row-list').empty();
            $('#rack-list').empty();

            $('#mode-csv').prop('checked', true);
            $('.csv-upload').show();
            $('#csvFile').val('');

            $('#server-hall-input, #row-input, #rack-input, #app-name, #ao-name, #rated-power')
                .prop('disabled', true)
                .css('opacity', '0.6');
        } finally {
            isUpdating = false;
        }
    }

    function initialize() {
        console.log('Initializing PDU Form...');
 startAutoRefresh();
        if ($('#contact-form').length === 0) {
            console.log('Not on form page, skipping initialization');
            return;
        }

        loadServerHalls();

        $('input[name="inputMode"]').off('change').on('change', function() {
            if (isUpdating) return;

            var mode = $(this).val();
            console.log('Mode changed to:', mode);

            try {
                isUpdating = true;

                if (mode === 'csv') {
                    $('.csv-upload').show();
                    $('#server-hall-input, #row-input, #rack-input, #app-name, #ao-name, #rated-power')
                        .prop('disabled', true)
                        .css('opacity', '0.6');
                } else {
                    $('.csv-upload').hide();
                    $('#server-hall-input, #row-input, #rack-input, #app-name, #ao-name, #rated-power')
                        .prop('disabled', false)
                        .css('opacity', '1');
                }
            } finally {
                isUpdating = false;
            }
        });

        $('#server-hall-input').off('change').on('change', onServerHallChange);
        $('#row-input').off('change').on('change', onRowChange);
        $('#rack-input').off('change').on('change', onRackChange);

        $('#server-hall-input, #row-input, #rack-input').off('click focus').on('click focus', function() {
            console.log('Input focused:', $(this).attr('id'));
        });

        $('#submit').off('click').on('click', function(e) {
            e.preventDefault();

            var inputMode = $('input[name="inputMode"]:checked').val();
            console.log('Submit clicked - Mode:', inputMode);

            if (inputMode === 'csv') {
                var csvFile = $('#csvFile')[0].files[0];
                if (csvFile) {
                    uploadCSVFile(csvFile, false);
                } else {
                    showErrorPopup('No File', 'Please select a CSV file to upload');
                }
            } else {
                submitRackData();
            }
        });

        $('#contact-form').on('submit', function(e) {
            e.preventDefault();
            return false;
        });

        $('input[name="inputMode"]:checked').trigger('change');

        console.log('PDU Form initialized successfully');
    }

    function initializeWithAutoRefresh() {
        initialize(); // Call your existing initialize

        // Start auto-refresh
        startAutoRefresh();

        // Store current selections on change
        $('#server-hall-input').on('change', function() {
            lastServerHall = $(this).val();
        });

        $('#row-input').on('change', function() {
            lastRow = $(this).val();
        });

        // Track mode changes
        $('input[name="inputMode"]').on('change', function() {
            currentMode = $(this).val();
        });
    }

    // Optional: Manual refresh button handler
    function manualRefresh() {
        console.log('Manual refresh triggered');
        refreshAllData();
        showInfoPopup('Refresh', 'Data refreshed successfully');
    }

    // Clean up on page unload
    function cleanupAutoRefresh() {
        stopAutoRefresh();
    }


    // Initialize when DOM is ready
    $(function() {
        initialize();

        initializeWithAutoRefresh();

            // Clean up when page is unloaded
            $(window).on('beforeunload', function() {
                cleanupAutoRefresh();
            });
    });

    // Return public API
    return {
        loadServerHalls: loadServerHalls,
        loadRows: loadRows,
        loadRacks: loadRacks,
        loadRackData: loadRackData,
        uploadCSVFile: uploadCSVFile,
        uploadCSVWithSkipExisting:uploadCSVWithSkipExisting,
        submitRackData: submitRackData,
        clearFormFields: clearFormFields,
        initialize: initialize,
        resetForm: resetForm,
        showErrorPopup: showErrorPopup,
        showSuccessPopup: showSuccessPopup,
        showInfoPopup: showInfoPopup,
        showConfirmPopup: showConfirmPopup,
        showDetailedErrorPopup: showDetailedErrorPopup,
        showRackSelectionPopup: showRackSelectionPopup,
        uploadCSVWithSelectedRacks: uploadCSVWithSelectedRacks
    };
});