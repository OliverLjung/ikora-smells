*** Test Cases ***
Conditional Teardown Is Safe
    [Teardown]    Run Keyword If Test Failed    Missing Never Called
    No Operation
