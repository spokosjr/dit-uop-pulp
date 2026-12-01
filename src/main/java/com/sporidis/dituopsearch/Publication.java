package com.sporidis.dituopsearch;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class Publication {

    private String id;              
    private String citationKey;     
    private String entryType;      
    private List<String> authors;   
    private String title;          
    private String venue; 
    private Integer year; 
    private String doi;  
    private String biburl; 

    public Publication() {
        this.authors = new ArrayList<>();
    }

    public Publication(String id, String citationKey, String entryType, List<String> authors,
                       String title, String venue, Integer year, String doi, String biburl) {
        this.id = id;
        this.citationKey = citationKey;
        this.entryType = entryType;
        this.authors = authors != null ? authors : new ArrayList<>();
        this.title = title;
        this.venue = venue;
        this.year = year;
        this.doi = doi;
        this.biburl = biburl;
    }



    @JsonIgnore
    public String getAuthorsAsString() {
        return authors == null ? "" : String.join(", ", authors);
    }


    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getCitationKey() { return citationKey; }
    public void setCitationKey(String citationKey) { this.citationKey = citationKey; }

    public String getEntryType() { return entryType; }
    public void setEntryType(String entryType) { this.entryType = entryType; }

    public List<String> getAuthors() { return authors; }
    public void setAuthors(List<String> authors) { this.authors = authors; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getVenue() { return venue; }
    public void setVenue(String venue) { this.venue = venue; }

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }

    public String getDoi() { return doi; }
    public void setDoi(String doi) { this.doi = doi; }

    public String getBiburl() { return biburl; }
    public void setBiburl(String biburl) { this.biburl = biburl; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Publication that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}