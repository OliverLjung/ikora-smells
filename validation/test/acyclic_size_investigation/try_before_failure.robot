*** Test Cases ***
Calls Before Failure
    TRY
        Before Failure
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
