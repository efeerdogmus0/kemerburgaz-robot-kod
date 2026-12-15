package org.firstinspires.ftc.teamcode;

import com.qualcomm.robotcore.eventloop.opmode.OpMode;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;

/**
 * Kablolama ve yön kontrolü. ROBOTU TAKOZA AL (tekerler havada olsun).
 *
 *   X / kare     : sol ön      Y / üçgen  : sağ ön
 *   A / çarpı    : sol arka    B / daire  : sağ arka
 *
 * Basılı tutulan tuşun tekeri robotu İLERİ götürecek yönde dönmeli ve o tekerin enkoder
 * değeri ARTMALI.
 *   - Yanlış teker dönüyorsa  : motor kablosu yanlış porta takılı.
 *   - Teker ters dönüyorsa    : Chassis.java'daki ilgili *_DIR sabitini değiştir.
 *   - Enkoder değişmiyorsa    : enkoder kablosu takılı değil ya da yanlış portta.
 *   - Enkoder azalıyorsa      : motor güç kablosunun (kırmızı/siyah) uçları ters.
 *
 * Ayrıca robotu elle itip odometry'yi kontrol et: ileri itince X, sola itince Y artmalı.
 */
@TeleOp(name = "Motor Testi", group = "Test")
public class MotorTest extends OpMode {

    private static final double TEST_POWER = 0.3;

    private Chassis chassis;

    @Override
    public void init() {
        chassis = new Chassis(hardwareMap);
        chassis.resetPoseAndCalibrate();
        telemetry.addLine("ROBOTU TAKOZA AL, sonra START'a bas.");
    }

    @Override
    public void loop() {
        chassis.update();

        chassis.leftFront.setPower(gamepad1.x ? TEST_POWER : 0);
        chassis.rightFront.setPower(gamepad1.y ? TEST_POWER : 0);
        chassis.leftBack.setPower(gamepad1.a ? TEST_POWER : 0);
        chassis.rightBack.setPower(gamepad1.b ? TEST_POWER : 0);

        telemetry.addLine("X: sol on   Y: sag on   A: sol arka   B: sag arka");
        telemetry.addData("Sol on   (leftFront)", chassis.leftFront.getCurrentPosition());
        telemetry.addData("Sag on   (rightFront)", chassis.rightFront.getCurrentPosition());
        telemetry.addData("Sol arka (leftBack)", chassis.leftBack.getCurrentPosition());
        telemetry.addData("Sag arka (rightBack)", chassis.rightBack.getCurrentPosition());
        telemetry.addLine();
        telemetry.addData("Pinpoint", chassis.pinpoint.getDeviceStatus());
        telemetry.addData("Odometry X (ileri +)", "%.0f mm", chassis.getX());
        telemetry.addData("Odometry Y (sola +)", "%.0f mm", chassis.getY());
        telemetry.addData("Aci (sola donus +)", "%.1f", chassis.getHeadingDeg());
        telemetry.addData("Pod ham X / Y", "%d / %d",
                chassis.pinpoint.getEncoderX(), chassis.pinpoint.getEncoderY());
    }

    @Override
    public void stop() {
        chassis.stop();
    }
}
