# Tournament Registration

Registration desk and accounting for a table tennis tournament: which players are entered in which disciplines, and whether they have paid their entry fees.

## Language

**Tournament Export**:
The XML file published by click-tt listing a tournament day's players, clubs and discipline entries. It is the source of registrations and carries no payment information.
_Avoid_: the file, XML, import file

**Payment Status**:
Whether a player has paid the entry fee for a discipline, recorded at the registration desk. It exists only in this application's database.
_Avoid_: paid flag, typl_paid

**Database Backup**:
A complete dump of this application's database at a point in time, including Payment Status and login users.
_Avoid_: backup (unqualified), export
