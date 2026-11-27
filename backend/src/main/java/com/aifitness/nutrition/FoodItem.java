package com.aifitness.nutrition;

/**
 * Alimento proposto nella ricerca. I valori sono per 100 g; {@code per100g} è {@code null} quando
 * vanno chiesti a parte (risultati di ricerca di Open Food Facts: {@code needsDetails = true}).
 *
 * @param source       BASE (elenco interno), OFF (Open Food Facts) o RECENT (già usato dall'utente)
 * @param ref          identificativo nella fonte (codice a barre per OFF), può essere {@code null}
 * @param servingGrams porzione proposta, può essere {@code null}
 */
public record FoodItem(
    String source,
    String ref,
    String name,
    String brand,
    Double servingGrams,
    Per100g per100g,
    boolean needsDetails
) {

    public record Per100g(double kcal, double proteinG, double carbsG, double fatG, Double fiberG) {}
}
