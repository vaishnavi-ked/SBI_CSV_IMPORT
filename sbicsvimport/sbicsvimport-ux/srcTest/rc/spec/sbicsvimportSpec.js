define([ 'nmodule/sbicsvimport/rc/sbicsvimport' ], function (sbicsvimport) {
  'use strict';

  describe("nmodule/sbicsvimport/rc/sbicsvimport", () => {
    it("can extol its own virtues", () => {
      expect(sbicsvimport.extolVirtues()).toBe('sbicsvimport is great!');
    });
  });
});
