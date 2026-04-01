# sbicsvimport

A superb Niagara module brought to you by Vaishnavi.

#### Module For CSV Import



```javascript
  require(['/nmodule/sbicsvimport/rc/SbicsvimportWidget'], function (SbicsvimportWidget) {
    var widget = new SbicsvimportWidget();
    widget.initialize($('#myWidgetGoesHere')).then(function () {
      return widget.load('my value');
    });
  });
```



## Building

This module builds with Gradle. The Gradle build will perform r.js optimization,
minification, and JSDoc generation. Just type: `gradlew :sbicsvimport:build`

## Development

You can do development on this module with the help of Grunt. Just cd into
the module directory and type `grunt watch` to begin; JSHint and Karma tests
will be run on every file save. You can also type `grunt jshint:src` and
`grunt karma` just to run them once.

Just type `grunt` for a listing of all options.