package org.tests.model.basic;

import io.ebean.annotation.Sensitive;

import jakarta.persistence.Embeddable;

@Embeddable
public class EBasicSensitiveCard {

  String brand;

  @Sensitive
  String cardNumber;

  public String getBrand() {
    return brand;
  }

  public void setBrand(String brand) {
    this.brand = brand;
  }

  public String getCardNumber() {
    return cardNumber;
  }

  public void setCardNumber(String cardNumber) {
    this.cardNumber = cardNumber;
  }
}
