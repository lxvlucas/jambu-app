package com.jambuapp.api.restaurante.places;

/** Ponto de um lugar do Google, só para mover a câmera do mapa: nunca é guardado (o ponto salvo é o que a pessoa confirma). */
public record Coordenada(double latitude, double longitude) {}
