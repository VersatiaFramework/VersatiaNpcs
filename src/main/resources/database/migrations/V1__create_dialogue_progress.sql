-- Where each dialogue goes on next time with each NPC speaking it, by account and owner: the player, or the character
-- they play when a plugin keeps characters (the owner is then the character's UUID). The node is the one the last
-- checkpoint named.
CREATE TABLE {prefix}dialogue_places (
    account  {uuid}       NOT NULL,
    owner    {uuid}       NOT NULL,
    dialogue VARCHAR(200) NOT NULL,
    npc      INT          NOT NULL,
    node     VARCHAR(64)  NOT NULL,
    PRIMARY KEY (account, owner, dialogue, npc)
) {table_options};

-- The flags set in each dialogue with each NPC, for the same owners, with when each was set.
CREATE TABLE {prefix}dialogue_flags (
    account  {uuid}       NOT NULL,
    owner    {uuid}       NOT NULL,
    dialogue VARCHAR(200) NOT NULL,
    npc      INT          NOT NULL,
    flag     VARCHAR(64)  NOT NULL,
    set_at   {timestamp}  NOT NULL,
    PRIMARY KEY (account, owner, dialogue, npc, flag)
) {table_options};
