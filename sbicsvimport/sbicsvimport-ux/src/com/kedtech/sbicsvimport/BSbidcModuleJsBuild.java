package com.kedtech.sbicsvimport;

import javax.baja.naming.BOrd;
import javax.baja.web.js.BJsBuild;

public class BSbidcModuleJsBuild extends BJsBuild
{
    public static final BSbidcModuleJsBuild INSTANCE = new BSbidcModuleJsBuild(
            "sbicsvimport", //webdev ID
            new BOrd[] {
                    BOrd.make("module://sbicsvimport/rc/sbicsvimport.built.min.js")
            }
    );

    protected BSbidcModuleJsBuild(String id, BOrd[] builtFiles) {
        super(id, builtFiles);
    }

    //TYPE and private constructor
}
