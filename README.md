# Combat Testing Commands (CTC)

A simple mod that adds a few useful commands to test fleets and bounties. Can safely be added to an ongoing save or removed. Compatible with **0.98.5**.

## Current commands
* **`MakeOfficer`**: Creates an officer with the exact personality, skills and level provided. Automatically added to a selected ship.
* **`AdjustOfficerSkill`**: Adjust the skills of an officer. Can remove or add a new skill, with various parameters to get the exact officer to modify.
* **`AddSpecials`**: Exactly what it does, adds special items in bulk.
* **`StartMagicBounty`**: Starts a MagicLib bounty board bounty and spawns the fleet, can reset active or completed bounties as well.
* **`StartIBB`**: Starts a specific IBB bounty directly and spawns its fleet. Does not affect your current IBB progress.
* **`ResetIBB`**: Resets the IBB progress entirely, the bar event also shows up right away. Can keep active IBB bounties or also end them.
* **`BountyTP`**: No more waste of time trying to find that hidden bounty fleet! Directly teleports you to any of your current active bounties, including bounty board bounties, IBB bounties, person bounties, as well as mission targets.
* **`RespawnFleet`**: Run the command once to take **ONE** snapshot of all fleets at the current location. Afterwards the command lists all saved fleets, select one and it will respawn next to your fleet with its full exact composition. Add the `snapshot` argument to update the current snapshot.

## Dependencies
* **LazyLib** 3.0+
* **MagicLib** 1.6+
* **Console Commands** 4.0+

### Optional
* **Ship/Weapon Pack**
