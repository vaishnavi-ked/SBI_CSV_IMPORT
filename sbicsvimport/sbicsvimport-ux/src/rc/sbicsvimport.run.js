require([
    'baja!',
    'nmodule/sbicsvimport/rc/form.main'
], function (
    baja,
    formModule
) {
    'use strict';

    console.log('=== sbicsvimport.run.js loaded ===');
    console.log('Form module loaded:', formModule ? 'Yes' : 'No');

    // The form module auto-initializes when loaded
    console.log('sbicsvimport.run.js initialization complete');
});