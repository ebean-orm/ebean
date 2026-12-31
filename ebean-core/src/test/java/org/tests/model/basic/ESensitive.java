package org.tests.model.basic;

import io.ebean.annotation.Sensitive;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class ESensitive {

  @Id
  Integer id;

  String name;

  @Sensitive
  String taxNumber;

  public Integer getId() {
    return id;
  }

  public void setId(Integer id) {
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
}
