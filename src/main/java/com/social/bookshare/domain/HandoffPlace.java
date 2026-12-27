package com.social.bookshare.domain;

import jakarta.persistence.*;

/** Owner-selected pickup information. Never derived from a storage location. */
@Embeddable
public class HandoffPlace {
    public enum Visibility { PUBLIC, AREA }
    @Enumerated(EnumType.STRING) @Column(name="handoff_visibility",length=12) private Visibility visibility;
    @Column(name="handoff_label",length=120) private String label;
    @Column(name="handoff_address",length=500) private String address;
    @Column(name="handoff_lat") private Double lat;
    @Column(name="handoff_lon") private Double lon;
    @Column(name="handoff_availability",length=300) private String availability;
    public record Area(double south,double north,double west,double east) {}
    protected HandoffPlace() {}
    public static HandoffPlace of(Visibility visibility,String label,String address,Double lat,Double lon,String availability) {
        validatePoint(lat,lon);
        if(visibility==null || label==null || label.isBlank() || label.length()>120 || (availability!=null && availability.length()>300)) throw new IllegalArgumentException("Invalid handoff information");
        if(visibility==Visibility.PUBLIC && (address==null || address.isBlank() || address.length()>500)) throw new IllegalArgumentException("Public handoff address is required");
        var result=new HandoffPlace(); result.visibility=visibility; result.label=label.strip(); result.availability=availability;
        result.address=visibility==Visibility.PUBLIC?address.strip():null;
        // A stable ~5 km latitude grid; raw AREA coordinates are discarded.
        result.lat=visibility==Visibility.AREA?round(cell(lat,-90,90)+0.025):lat;
        result.lon=visibility==Visibility.AREA?round(cell(lon,-180,180)+0.025):lon;
        return result;
    }
    private static double cell(double value,double min,double max) { return Math.rint(Math.min(max-0.05,Math.floor((value-min)/0.05)*0.05+min)*1e6)/1e6; }
    private static double round(double value) { return Math.rint(value*1e6)/1e6; }
    public static void validatePoint(Double lat,Double lon) {
        if(lat==null || lon==null || !Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat)>90 || Math.abs(lon)>180) throw new IllegalArgumentException("Invalid coordinates");
    }
    public Visibility getVisibility() { return visibility; }
    public String getLabel() { return label; }
    public String getAddress() { return address; }
    public Double getLat() { return lat; }
    public Double getLon() { return lon; }
    public String getAvailability() { return availability; }
    public Area getArea() { return visibility==Visibility.AREA?new Area(round(lat-0.025),round(lat+0.025),round(lon-0.025),round(lon+0.025)):null; }
}
