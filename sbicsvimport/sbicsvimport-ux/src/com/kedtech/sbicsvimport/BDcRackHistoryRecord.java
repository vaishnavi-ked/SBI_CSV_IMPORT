package com.kedtech.sbicsvimport;

import javax.baja.history.BTrendRecord;
import javax.baja.nre.annotations.NiagaraProperties;
import javax.baja.nre.annotations.NiagaraProperty;
import javax.baja.nre.annotations.NiagaraType;
import javax.baja.sys.*;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

@NiagaraType
@NiagaraProperties({
        @NiagaraProperty(name = "dcName", type = "String", defaultValue = ""),
        @NiagaraProperty(name = "serverHall", type = "String", defaultValue = ""),
        @NiagaraProperty(name = "row", type = "String", defaultValue = ""),
        @NiagaraProperty(name = "rackNo", type = "String", defaultValue = ""),
        @NiagaraProperty(name = "applicationName", type = "String", defaultValue = ""),
        @NiagaraProperty(name = "aoName", type = "String", defaultValue = ""),
        @NiagaraProperty(name = "ratedPower", type = "double", defaultValue = "0.0"),
        @NiagaraProperty(name = "updatedBy", type = "String", defaultValue = ""),
        @NiagaraProperty(name = "lastUpdated", type = "BAbsTime", defaultValue = "BAbsTime.now()")
})
public class BDcRackHistoryRecord
        extends BTrendRecord
{
    // Properties FIRST
    public static final Property dcName = newProperty(0, BString.make(""), null);
    public static final Property serverHall = newProperty(0, BString.make(""), null);
    public static final Property row = newProperty(0, BString.make(""), null);
    public static final Property rackNo = newProperty(0, BString.make(""), null);
    public static final Property applicationName = newProperty(0, BString.make(""), null);
    public static final Property aoName = newProperty(0, BString.make(""), null);
    public static final Property ratedPower = newProperty(0, BDouble.make(0.0), null);
    public static final Property updatedBy = newProperty(0, BString.make(""), null);
    public static final Property lastUpdated = newProperty(0, BAbsTime.NULL, null);

    // Type LAST
    public static final Type TYPE = Sys.loadType(BDcRackHistoryRecord.class);

    public BDcRackHistoryRecord() {
        super();
    }

    @Override
    public boolean isFixedSize() {
        return false;
    }

    @Override
    public Type getType() { return TYPE; }

    // Required abstract method implementations
    @Override
    public Property getValueProperty() {
        // Return the main value property - use ratedPower as primary value
        return ratedPower;
    }

    @Override
    protected void doReadTrend(DataInput input) throws IOException {
        // Read custom fields from binary stream
        setDcName(input.readUTF());
        setServerHall(input.readUTF());
        setRow(input.readUTF());
        setRackNo(input.readUTF());
        setApplicationName(input.readUTF());
        setAoName(input.readUTF());
        setRatedPower(input.readDouble());
        setUpdatedBy(input.readUTF());

        long time = input.readLong();
        if (time != 0) {
            setLastUpdated(BAbsTime.make(time));
        }
    }

    @Override
    protected void doWriteTrend(DataOutput output) throws IOException {
        // Write custom fields to binary stream
        output.writeUTF(getDcName() != null ? getDcName() : "");
        output.writeUTF(getServerHall() != null ? getServerHall() : "");
        output.writeUTF(getRow() != null ? getRow() : "");
        output.writeUTF(getRackNo() != null ? getRackNo() : "");
        output.writeUTF(getApplicationName() != null ? getApplicationName() : "");
        output.writeUTF(getAoName() != null ? getAoName() : "");
        output.writeDouble(getRatedPower());
        output.writeUTF(getUpdatedBy() != null ? getUpdatedBy() : "");

        BAbsTime lastUpdated = getLastUpdated();
        output.writeLong(lastUpdated != null ? lastUpdated.getMillis() : 0);
    }

    // Getters and Setters
    public String getDcName() { return getString(dcName); }
    public void setDcName(String v) { setString(dcName, v, null); }

    public String getServerHall() { return getString(serverHall); }
    public void setServerHall(String v) { setString(serverHall, v, null); }

    public String getRow() { return getString(row); }
    public void setRow(String v) { setString(row, v, null); }

    public String getRackNo() { return getString(rackNo); }
    public void setRackNo(String v) { setString(rackNo, v, null); }

    public String getApplicationName() { return getString(applicationName); }
    public void setApplicationName(String v) { setString(applicationName, v, null); }

    public String getAoName() { return getString(aoName); }
    public void setAoName(String v) { setString(aoName, v, null); }

    public double getRatedPower() { return getDouble(ratedPower); }
    public void setRatedPower(double v) { setDouble(ratedPower, v, null); }

    public String getUpdatedBy() { return getString(updatedBy); }
    public void setUpdatedBy(String v) { setString(updatedBy, v, null); }

    public BAbsTime getLastUpdated() { return (BAbsTime) get(lastUpdated); }
    public void setLastUpdated(BAbsTime v) { set(lastUpdated, v, null); }

    /**
     * Initialize from BDcRack
     */
    public void initFromDcRack(BDcRack rack) {
        if (rack != null) {
            setDcName(rack.getDcName());
            setServerHall(rack.getServerHall());
            setRow(rack.getRow());
            setRackNo(rack.getRackNo());
            setApplicationName(rack.getApplicationName());
            setAoName(rack.getAoName());
            setRatedPower(rack.getRatedPower());
            setUpdatedBy(rack.getUpdatedBy());
            setLastUpdated(BAbsTime.now());
        }
    }

    /**
     * Get display string
     */
    public String getDisplayString() {
        return String.format("Rack: %s_%s, Rated: %.1f kW",
                getDcName(), getRackNo(), getRatedPower());
    }

    /**
     * Get value for trend display (required by BTrendRecord)
     */
    public double getValue() {
        return getRatedPower();
    }

    /**
     * Set value (required for some operations)
     */
    public void setValue(double value) {
        setRatedPower(value);
    }
}