package org.tests.model.basic;

import jakarta.persistence.Embeddable;

@Embeddable
public class EBasicSensitiveAddress {

  String street;

  String city;

  public String getStreet() {
    return street;
  }

  public void setStreet(String street) {
    this.street = street;
  }

  public String getCity() {
    return city;
  }

  public void setCity(String city) {
    this.city = city;
  }
}
