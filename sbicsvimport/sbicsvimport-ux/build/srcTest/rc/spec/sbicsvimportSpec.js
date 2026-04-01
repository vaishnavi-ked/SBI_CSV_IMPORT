define(['nmodule/sbicsvimport/rc/sbicsvimport'], function (sbicsvimport) {
  'use strict';

  describe("nmodule/sbicsvimport/rc/sbicsvimport", function () {
    it("can extol its own virtues", function () {
      expect(sbicsvimport.extolVirtues()).toBe('sbicsvimport is great!');
    });
  });
});
