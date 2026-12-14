package net.minecraft.client.gui;

public interface IProgressMeter {
    String[] lanSearchStates = {"oooooo", "Oooooo", "oOoooo", "ooOooo", "oooOoo", "ooooOo", "oooooO"};

    void doneLoading();
}