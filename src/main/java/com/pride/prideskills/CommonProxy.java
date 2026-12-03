package com.pride.prideskills;

import com.pride.prideskills.net.Net;
import net.minecraft.nbt.NBTTagCompound;

/** dedicated server: the client-only packet handlers do nothing */
public class CommonProxy {
    public void pre() {}
    public void init() {}
    public void onDefs(String json) {}
    public void onProgress(NBTTagCompound tag) {}
    public void onPop(Net.Pop pop) {}
}
