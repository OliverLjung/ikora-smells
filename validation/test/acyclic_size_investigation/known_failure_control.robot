*** Test Cases ***
Known Failure Control
    TRY
        No Operation
        Fail    expected
        Never Reached
    EXCEPT    expected
        Handler
    FINALLY
        Cleanup
    END

*** Keywords ***
Before Failure
    Log    reached before failure
Never Reached
    Log    this never runs
Handler
    Log    handled
Cleanup
    Log    cleaned

