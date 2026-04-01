// CSV Upload and Form Update Logic
// ============ FUNCTION TO LOAD SERVER HALLS ============
function loadServerHalls() {
    console.log('Loading server halls...');

    var xhr = new XMLHttpRequest();
    xhr.open('GET', '/sbicsvimport/csv/upload/getServerHalls?dcName=SBI%20DC', true);

    xhr.onload = function() {
        if (xhr.status === 200) {
            try {
                var response = JSON.parse(xhr.responseText);
                console.log('Server halls response:', response);

                var select = $('#server-hall');
                select.empty();
                select.append('<option value="" disabled selected>-- Select Server Hall --</option>');

                // Check if response.success is true and halls exists
                if (response && response.success === true) {
                    // Check if halls is an array
                    if (Array.isArray(response.halls)) {
                        if (response.halls.length > 0) {
                            response.halls.forEach(function(hall) {
                                select.append('<option value="' + hall + '">' + hall + '</option>');
                            });
                            console.log('Added ' + response.halls.length + ' server halls');
                        } else {
                            select.append('<option value="" disabled>No server halls available</option>');
                        }
                    } else {
                        console.error('halls is not an array:', response.halls);
                        select.append('<option value="" disabled>Invalid data format</option>');
                    }
                } else {
                    console.error('Server returned error:', response.message);
                    select.append('<option value="" disabled>Error loading halls</option>');
                }
            } catch (e) {
                console.error('Error parsing server halls:', e);
                $('#server-hall').empty().append('<option value="" disabled>Error loading halls</option>');
            }
        } else {
            console.error('Server returned status:', xhr.status);
            $('#server-hall').empty().append('<option value="" disabled>Failed to load halls</option>');
        }
    };

    xhr.onerror = function() {
        console.error('Network error loading server halls');
        $('#server-hall').empty().append('<option value="" disabled>Network error</option>');
    };

    xhr.send();
}

// ============ FUNCTION TO LOAD ROWS ============
function loadRows(serverHall) {
    // Don't make API call if serverHall is empty or null
    if (!serverHall || serverHall.trim() === '') {
        console.log('No server hall selected, clearing rows');
        var select = $('#row-dropdown');
        select.empty();
        select.append('<option value="" disabled selected>-- Please choose row --</option>');
        return;
    }

    console.log('Loading rows for server hall:', serverHall);

    var xhr = new XMLHttpRequest();
    xhr.open('GET', '/sbicsvimport/csv/upload/getRows?dcName=SBI%20DC&serverHall=' + encodeURIComponent(serverHall.trim()), true);

    xhr.onload = function() {
        if (xhr.status === 200) {
            try {
                var response = JSON.parse(xhr.responseText);
                console.log('Rows response:', response);

                var select = $('#row-dropdown');
                select.empty();
                select.append('<option value="" disabled selected>-- Please choose row --</option>');

                if (response && response.success === true) {
                    if (Array.isArray(response.rows)) {
                        if (response.rows.length > 0) {
                            response.rows.forEach(function(row) {
                                select.append('<option value="' + row + '">' + row + '</option>');
                            });
                            console.log('Added ' + response.rows.length + ' rows');
                        } else {
                            select.append('<option value="" disabled>No rows available</option>');
                        }
                    } else {
                        console.error('rows is not an array:', response.rows);
                        select.append('<option value="" disabled>Invalid data format</option>');
                    }
                } else {
                    console.error('Server returned error:', response.message);
                    select.append('<option value="" disabled>Error loading rows</option>');
                }
            } catch (e) {
                console.error('Error parsing rows:', e);
                $('#row-dropdown').empty().append('<option value="" disabled>Error loading rows</option>');
            }
        }
    };

    xhr.onerror = function() {
        console.error('Network error loading rows');
        $('#row-dropdown').empty().append('<option value="" disabled>Network error</option>');
    };

    xhr.send();
}

// ============ FUNCTION TO LOAD RACKS ============
function loadRacks(serverHall, row) {
    // Don't make API call if parameters are empty or null
    if (!serverHall || serverHall.trim() === '' || !row || row.trim() === '') {
        console.log('Missing parameters for loadRacks - serverHall:', serverHall, 'row:', row);
        var select = $('#rack-dropdown');
        select.empty();
        select.append('<option value="" disabled selected>-- Please choose rack --</option>');
        return;
    }

    console.log('Loading racks for server hall:', serverHall, 'row:', row);

    var xhr = new XMLHttpRequest();
    xhr.open('GET', '/sbicsvimport/csv/upload/getRacks?dcName=SBI%20DC&serverHall=' + encodeURIComponent(serverHall.trim()) + '&row=' + encodeURIComponent(row.trim()), true);

    xhr.onload = function() {
        if (xhr.status === 200) {
            try {
                var response = JSON.parse(xhr.responseText);
                console.log('Racks response:', response);

                var select = $('#rack-dropdown');
                select.empty();
                select.append('<option value="" disabled selected>-- Please choose rack --</option>');

                if (response && response.success === true) {
                    if (Array.isArray(response.racks)) {
                        if (response.racks.length > 0) {
                            response.racks.forEach(function(rack) {
                                select.append('<option value="' + rack.rackNo + '">' + rack.rackNo + '</option>');
                            });
                            console.log('Added ' + response.racks.length + ' racks');
                        } else {
                            select.append('<option value="" disabled>No racks available</option>');
                        }
                    } else {
                        console.error('racks is not an array:', response.racks);
                        select.append('<option value="" disabled>Invalid data format</option>');
                    }
                } else {
                    console.error('Server returned error:', response.message);
                    select.append('<option value="" disabled>Error loading racks</option>');
                }
            } catch (e) {
                console.error('Error parsing racks:', e);
                $('#rack-dropdown').empty().append('<option value="" disabled>Error loading racks</option>');
            }
        }
    };

    xhr.onerror = function() {
        console.error('Network error loading racks');
        $('#rack-dropdown').empty().append('<option value="" disabled>Network error</option>');
    };

    xhr.send();
}

// Update the event handlers to ensure proper validation
$(document).ready(function() {
    // Load initial dropdown data
    loadServerHalls();

    // Server Hall change event
    $('#server-hall').change(function() {
        var serverHall = $(this).val();
        console.log('Server hall changed to:', serverHall);

        // Clear dependent dropdowns
        $('#row-dropdown').empty().append('<option value="" disabled selected>-- Please choose row --</option>');
        $('#rack-dropdown').empty().append('<option value="" disabled selected>-- Please choose rack --</option>');

        // Clear form fields
        clearFormFields();

        // Load rows only if serverHall has a value
        if (serverHall && serverHall.trim() !== '') {
            loadRows(serverHall);
        }
    });

    // Row change event
    $('#row-dropdown').change(function() {
        var serverHall = $('#server-hall').val();
        var row = $(this).val();
        console.log('Row changed to:', row, 'Server hall:', serverHall);

        // Clear dependent dropdown
        $('#rack-dropdown').empty().append('<option value="" disabled selected>-- Please choose rack --</option>');

        // Clear form fields
        clearFormFields();

        // Load racks only if both parameters have values
        if (serverHall && serverHall.trim() !== '' && row && row.trim() !== '') {
            loadRacks(serverHall, row);
        }
    });

    // Rack change event - load existing rack data
    $('#rack-dropdown').change(function() {
        var rackNo = $(this).val();
        console.log('Rack changed to:', rackNo);

        if (rackNo && rackNo.trim() !== '') {
            loadRackData(rackNo);
        } else {
            clearFormFields();
        }
    });

    // Form submit handler
    $('#contact-form').on('submit', function(e) {
        e.preventDefault();

        // Check if CSV file is selected
        var csvFile = $('#csvFile')[0].files[0];

        if (csvFile) {
            // CSV Upload Mode - Process CSV file
            uploadCSVFile(csvFile);
        } else {
            // Single Rack Entry Mode - Submit form data
            submitRackData();
        }
    });

    // CSV file change handler - preview only
    $('#csvFile').change(function(e) {
        var file = e.target.files[0];
        if (file) {
            // Just show preview, don't auto-upload
            var reader = new FileReader();
            reader.onload = function(e) {
                var csvContent = e.target.result;
                var lines = csvContent.split('\n');

                // Show preview in a status div
                var previewHtml = '<div style="margin-top:10px; padding:10px; background:#f0f0f0; border-radius:4px;">';
                previewHtml += '<strong>CSV Preview (First 5 rows):</strong><br>';
                for (var i = 0; i < Math.min(5, lines.length); i++) {
                    previewHtml += '<code style="display:block; color:#666;">' + escapeHtml(lines[i]) + '</code>';
                }
                previewHtml += '<p style="color:#28a745; margin-top:10px;">✓ CSV loaded. Click SUBMIT to import.</p>';
                previewHtml += '</div>';

                // Remove any existing preview
                $('.csv-preview').remove();
                $(previewHtml).insertAfter('#csvFile').addClass('csv-preview');
            };
            reader.readAsText(file);
        }
    });

    // Clear CSV preview when file input is clicked
    $('#csvFile').on('click', function() {
        $('.csv-preview').remove();
    });

    // Clear CSV preview when reset button is clicked
    $('button[type="reset"]').click(function() {
        setTimeout(function() {
            $('.csv-preview').remove();
            $('#csvFile').val('');
        }, 100);
    });

    // Popup OK button
    $('#popup-ok').click(function() {
        $('.popup').hide();
        $('#contact-form')[0].reset();
        loadServerHalls();
        $('.csv-preview').remove();
        $('#csvFile').val('');

        // Clear all dropdowns
        $('#row-dropdown').empty().append('<option value="" disabled selected>-- Please choose row --</option>');
        $('#rack-dropdown').empty().append('<option value="" disabled selected>-- Please choose rack --</option>');
    });
});
// ============ FUNCTION TO LOAD ROWS ============
// function loadRows(serverHall) {
//     if (!serverHall) return;
//
//     var xhr = new XMLHttpRequest();
//     xhr.open('GET', '/sbicsvimport/csv/upload/getRows?dcName=SBI%20DC&serverHall=' + encodeURIComponent(serverHall), true);
//
//     xhr.onload = function() {
//         if (xhr.status === 200) {
//             try {
//                 var response = JSON.parse(xhr.responseText);
//                 console.log('Rows response:', response);
//
//                 // ✅ FIX: Access response.rows
//                 if (response.success && Array.isArray(response.rows)) {
//                     var select = $('#row-dropdown');
//                     select.empty();
//                     select.append('<option value="" disabled selected>-- Please choose row --</option>');
//
//                     response.rows.forEach(function(row) {
//                         select.append('<option value="' + row + '">' + row + '</option>');
//                     });
//                 }
//             } catch (e) {
//                 console.error('Error parsing rows:', e);
//             }
//         }
//     };
//     xhr.send();
// }
//
// // ============ FUNCTION TO LOAD RACKS ============
// function loadRacks(serverHall, row) {
//     if (!serverHall || !row) return;
//
//     var xhr = new XMLHttpRequest();
//     xhr.open('GET', '/sbicsvimport/csv/upload/getRacks?dcName=SBI%20DC&serverHall=' + encodeURIComponent(serverHall) + '&row=' + encodeURIComponent(row), true);
//
//     xhr.onload = function() {
//         if (xhr.status === 200) {
//             try {
//                 var response = JSON.parse(xhr.responseText);
//                 console.log('Racks response:', response);
//
//                 // ✅ FIX: Access response.racks
//                 if (response.success && Array.isArray(response.racks)) {
//                     var select = $('#rack-dropdown');
//                     select.empty();
//                     select.append('<option value="" disabled selected>-- Please choose rack --</option>');
//
//                     response.racks.forEach(function(rack) {
//                         select.append('<option value="' + rack.rackNo + '">' + rack.rackNo + '</option>');
//                     });
//                 }
//             } catch (e) {
//                 console.error('Error parsing racks:', e);
//             }
//         }
//     };
//     xhr.send();
// }

// ============ FUNCTION TO LOAD EXISTING RACK DATA ============
function loadRackData(rackNo) {
    if (!rackNo) return;

    var xhr = new XMLHttpRequest();
    xhr.open('GET', '/sbicsvimport/csv/upload/getPDURack?rackNo=' + encodeURIComponent(rackNo), true);

    xhr.onload = function() {
        if (xhr.status === 200) {
            try {
                var response = JSON.parse(xhr.responseText);
                console.log('Rack data response:', response);

                // ✅ This one is already correct - uses response.success and response.applicationName etc.
                if (response.success) {
                    // Populate form fields with existing data
                    $('#app-name').val(response.applicationName || '');
                    $('#ao-name').val(response.aoName || '');
                    $('#power-capacity').val(response.powerCapacity || '');
                    $('#alloted-power').val(response.ratedPower || '');
                    $('#available-power').val(response.availablePower || '');
                } else {
                    // Clear form for new rack
                    clearFormFields();
                }
            } catch (e) {
                console.log('Error parsing response:', e);
                clearFormFields();
            }
        }
    };
    xhr.send();
}

// ============ FUNCTION FOR CSV FILE UPLOAD ============
function uploadCSVFile(file) {
    var statusDiv = $('#status');
    if (statusDiv.length === 0) {
        $('.container-fluid').append('<div id="status" class="status"></div>');
        statusDiv = $('#status');
    }

    statusDiv.html('<div style="text-align:center;"><div class="spinner"></div><p>Processing CSV file...</p></div>');
    statusDiv.show();

    var reader = new FileReader();

    reader.onload = function(e) {
        var csvContent = e.target.result;

        var xhr = new XMLHttpRequest();
        xhr.open('POST', '/sbicsvimport/csv/upload', true);
        xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');

        xhr.onload = function() {
            if (xhr.status === 200) {
                try {
                    var response = JSON.parse(xhr.responseText);

                    // Check if response contains success status
                    if (response.success || xhr.responseText.includes("Import Completed")) {
                        statusDiv.html('<p style="color: green;">✅ CSV import completed successfully</p>');

                        // Show success popup
                        $('.popup').show();

                        // Clear form after successful CSV import
                        setTimeout(function() {
                            $('#contact-form')[0].reset();
                            loadServerHalls();
                            statusDiv.fadeOut();
                            $('.csv-preview').remove();
                            $('#csvFile').val('');
                        }, 2000);
                    } else {
                        statusDiv.html('<p style="color: red;">❌ ' + (response.message || 'Import failed') + '</p>');
                    }
                } catch (e) {
                    // Handle non-JSON response
                    if (xhr.responseText.includes("Import Completed")) {
                        statusDiv.html('<p style="color: green;">✅ CSV import completed successfully</p>');
                        $('.popup').show();
                        setTimeout(function() {
                            $('#contact-form')[0].reset();
                            loadServerHalls();
                            statusDiv.fadeOut();
                            $('.csv-preview').remove();
                            $('#csvFile').val('');
                        }, 2000);
                    } else {
                        statusDiv.html('<p style="color: green;">✅ ' + xhr.responseText + '</p>');
                    }
                }
            } else {
                statusDiv.html('<p style="color: red;">❌ Upload failed: ' + xhr.status + '</p>');
            }
        };

        xhr.onerror = function() {
            statusDiv.html('<p style="color: red;">❌ Network error</p>');
        };

        // Send CSV data - FIXED action to match servlet
        var params = 'csvContent=' + encodeURIComponent(csvContent) +
            '&delimiter=,' +
            '&hasHeader=true' +
            '&updateMode=both' +
            '&action=importPDUCSV';  // ← CHANGED from importCSV to importPDUCSV

        xhr.send(params);
    };

    reader.readAsText(file);
}

// ============ FUNCTION TO CLEAR FORM FIELDS ============
function clearFormFields() {
    $('#app-name').val('');
    $('#ao-name').val('');
    $('#power-capacity').val('');
    $('#alloted-power').val('');
    $('#available-power').val('');
}

// ============ HELPER FUNCTION TO ESCAPE HTML ============
function escapeHtml(text) {
    var div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML;
}

// ============ ADD SPINNER CSS ============
var style = document.createElement('style');
style.innerHTML = `
    .spinner {
        border: 4px solid #f3f3f3;
        border-top: 4px solid #3498db;
        border-radius: 50%;
        width: 40px;
        height: 40px;
        animation: spin 1s linear infinite;
        margin: 0 auto 15px;
    }
    @keyframes spin {
        0% { transform: rotate(0deg); }
        100% { transform: rotate(360deg); }
    }
    .status {
        margin-top: 20px;
        padding: 15px;
        border-radius: 4px;
        display: none;
        background: #f8f9fa;
        border: 1px solid #ddd;
    }
`;
document.head.appendChild(style);