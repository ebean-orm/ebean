package org.tests.model.basic;

import io.ebean.annotation.DbArray;
import io.ebean.annotation.DbJson;
import io.ebean.annotation.Sensitive;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "e_basic_sensitive")
public class EBasicSensitive {

  @Id
  long id;

  String name;

  @Sensitive
  String taxNumber;

  @Sensitive
  LocalDate dob;

  @Sensitive
  Double balance;

  @Sensitive
  Long riskFlags;

  @Sensitive
  @DbJson
  Map<String, Object> profile;

  @Sensitive
  @DbArray
  List<String> phoneNumbers;

  @Embedded
  EBasicSensitiveCard card;

  @Sensitive
  @Embedded
  EBasicSensitiveAddress address;

  @Version
  long version;

  public long getId() {
    return id;
  }

  public void setId(long id) {
    this.id = id;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getTaxNumber() {
    return taxNumber;
  }

  public void setTaxNumber(String taxNumber) {
    this.taxNumber = taxNumber;
  }

  public LocalDate getDob() {
    return dob;
  }

  public void setDob(LocalDate dob) {
    this.dob = dob;
  }

  public Double getBalance() {
    return balance;
  }

  public void setBalance(Double balance) {
    this.balance = balance;
  }

  public Long getRiskFlags() {
    return riskFlags;
  }

  public void setRiskFlags(Long riskFlags) {
    this.riskFlags = riskFlags;
  }

  public Map<String, Object> getProfile() {
    return profile;
  }

  public void setProfile(Map<String, Object> profile) {
    this.profile = profile;
  }

  public List<String> getPhoneNumbers() {
    return phoneNumbers;
  }

  public void setPhoneNumbers(List<String> phoneNumbers) {
    this.phoneNumbers = phoneNumbers;
  }

  public EBasicSensitiveCard getCard() {
    return card;
  }

  public void setCard(EBasicSensitiveCard card) {
    this.card = card;
  }

  public EBasicSensitiveAddress getAddress() {
    return address;
  }

  public void setAddress(EBasicSensitiveAddress address) {
    this.address = address;
  }

  public long getVersion() {
    return version;
  }

  public void setVersion(long version) {
    this.version = version;
  }
}
