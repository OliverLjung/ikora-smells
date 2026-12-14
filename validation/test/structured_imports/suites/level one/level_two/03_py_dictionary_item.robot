*** Settings ***
Variables    ../../../data files/config.py
Resource    ../${PATHS}[resource]
*** Test Cases ***
03_py_dictionary_item
    Shared Action
