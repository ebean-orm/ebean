package io.ebeaninternal.server.expression;

import org.junit.jupiter.api.Test;
import org.tests.model.basic.ESensitive;

import static org.assertj.core.api.Assertions.assertThat;

class NativeILikeExpressionTest extends BaseExpressionTest {

  @Test
  void addBindValues_sensitiveProperty_logsFixedMask() {
    TDSpiExpressionRequest request = new TDSpiExpressionRequest(getBeanDescriptor(ESensitive.class));
    new NativeILikeExpression("taxNumber", "%6789").addBindValues(request);

    assertThat(request.bindValues).containsExactly("%6789");
    assertThat(request.maskedValues).containsExactly("****");
  }

  @Test
  void addBindValues_otherProperty_bindsValue() {
    TDSpiExpressionRequest request = new TDSpiExpressionRequest(getBeanDescriptor(ESensitive.class));
    new NativeILikeExpression("name", "%rob").addBindValues(request);

    assertThat(request.bindValues).containsExactly("%rob");
    assertThat(request.maskedValues).isEmpty();
  }
}
