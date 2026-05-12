#include <SoftwareSerial.h>

// RX en pin 10, TX en pin 11 (Recuerda el divisor de voltaje para el RX del HC-05)
SoftwareSerial BT(10, 11); 

const int pirPin = 2;
const int ledPin = 13; // Funciona para tu LED verde o rojo

bool alarmaActiva = false;
bool estadoAnteriorPir = false;

void setup() {
  Serial.begin(9600); // Para debug en la computadora
  BT.begin(9600);     // Velocidad de comunicación con "verdoso"
  
  pinMode(pirPin, INPUT);
  pinMode(ledPin, OUTPUT);
  digitalWrite(ledPin, LOW);

  // --- FASE DE CALIBRACIÓN ---
  Serial.println("Calibrando sensor PIR... Por favor espera 15 segundos.");
  delay(15000); // Tiempo crítico para que el HC-SR501 estabilice sus lecturas infrarrojas
  Serial.println("¡Sensor estabilizado!");
  Serial.println("Sistema iniciado. Esperando comandos Bluetooth...");
}

void loop() {
  // 1. Escuchar comandos desde la App (Celular -> Arduino)
  if (BT.available()) {
    char cmd = BT.read();
    
    Serial.print("Comando recibido del celular: ");
    Serial.println(cmd);
    
    if (cmd == '1') {
      alarmaActiva = true;
      Serial.println("Alarma ACTIVADA");
    } else if (cmd == '0') {
      alarmaActiva = false;
      digitalWrite(ledPin, LOW); // Apagar LED por seguridad
      estadoAnteriorPir = false; // Reiniciar estado
      Serial.println("Alarma DESACTIVADA");
    }
  }

  // 2. Lógica de detección (Arduino -> Celular)
  if (alarmaActiva) {
    bool movimiento = digitalRead(pirPin);
    
    if (movimiento) {
      digitalWrite(ledPin, HIGH);
      if (!estadoAnteriorPir) {
        BT.print("M:1\n"); // Enviar aviso de movimiento a la app
        Serial.println("Enviado: M:1");
        estadoAnteriorPir = true;
      }
    } else {
      digitalWrite(ledPin, LOW);
      if (estadoAnteriorPir) {
        BT.print("M:0\n"); // Enviar aviso de reposo a la app
        Serial.println("Enviado: M:0");
        estadoAnteriorPir = false;
      }
    }
  }
  
  delay(50); // Pequeña pausa para estabilidad
}
