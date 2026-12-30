package org.tests.model.array;

import io.ebean.annotation.DbArray;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Entity
public class EArrayCustomBean {

  @Id
  long id;

  @DbArray(length = 1000)
  List<ArrayUuidId> uuidIds = new ArrayList<>();

  @DbArray(length = 1000)
  Set<ArrayLongId> longIds = new LinkedHashSet<>();

  @DbArray(length = 1000)
  List<ArrayCode> codes = new ArrayList<>();
}
